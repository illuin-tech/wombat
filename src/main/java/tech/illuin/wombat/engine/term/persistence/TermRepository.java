package tech.illuin.wombat.engine.term.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.TermPage;
import tech.illuin.wombat.engine.term.TermQuery;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.dialect.JsonPathDialect;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The terms the modules list and the wombat terms, as the catalog writes and searches them.
 */
@ApplicationScoped
public class TermRepository extends Repository<TermEntity, TermEntity.Key>
{
    private final JsonPathDialect dialect;
    private final ObjectMapper mapper;

    private static final TypeReference<Map<String, MetadataValue>> METADATA = new TypeReference<>() {};
    private static final String COLUMNS = "format, term, vocabulary, term_key, name, metadata, first_listed_at, listed_at, unlisted_at, successor";

    private static final Logger logger = LoggerFactory.getLogger(TermRepository.class);

    @Inject
    public TermRepository(JsonPathDialect dialect, ObjectMapper mapper)
    {
        super(TermEntity.class);
        this.dialect = dialect;
        this.mapper = mapper;
    }

    public TermRepository()
    {
        this(null, null);
    }

    /**
     * Writes what a listing of {@code vocabulary} got: its terms, listed as of {@code now}, the first of a term listed
     * twice kept. A term of the vocabulary that no listing held for {@code unlistedAfter} counts as unlisted.
     */
    @Transactional
    public void saveListing(Vocabulary vocabulary, String module, List<TermEntry> entries, Instant now, Duration unlistedAfter)
    {
        Map<TermEntity.Key, TermEntity> known = this.getEntityManager()
            .createQuery("FROM TermEntity t WHERE t.vocabulary = :vocabulary", TermEntity.class)
            .setParameter("vocabulary", vocabulary.prefix())
            .getResultStream()
            .collect(Collectors.toMap(entity -> new TermEntity.Key(entity.format, entity.term), Function.identity()));
        Set<TermEntity.Key> listed = new HashSet<>();
        for (TermEntry entry : entries)
        {
            if (!entry.term().vocabulary().equals(vocabulary))
            {
                logger.warn("Term {} is not of vocabulary {}, which module {} declares: it is not kept", entry.term().value(), vocabulary, module);
                continue;
            }
            Optional<TermFormat> format = TermFormat.of(entry.term().getClass());
            if (format.isEmpty())
            {
                logger.warn("Term {} of vocabulary {} has no term format, it is not kept", entry.term(), vocabulary);
                continue;
            }
            TermEntity.Key key = new TermEntity.Key(format.get().format(), entry.term().value());
            if (!listed.add(key))
                continue;
            TermEntity entity = known.get(key);
            boolean added = entity == null;
            if (added)
            {
                entity = new TermEntity();
                entity.format = key.format;
                entity.term = key.term;
                entity.firstListedAt = now;
            }
            entity.vocabulary = vocabulary.prefix();
            entity.key = entry.term().key();
            entity.name = entry.name();
            entity.metadata = this.write(entry.metadata());
            entity.listedAt = now;
            entity.unlistedAt = null;
            if (added)
                this.entityManager.persist(entity);
        }
        this.getEntityManager()
            .createQuery("UPDATE TermEntity t SET t.unlistedAt = :now WHERE t.vocabulary = :vocabulary AND t.unlistedAt IS NULL AND t.listedAt < :since")
            .setParameter("now", now)
            .setParameter("vocabulary", vocabulary.prefix())
            .setParameter("since", now.minus(unlistedAfter))
            .executeUpdate();
        TermVocabularyEntity state = this.vocabulary(vocabulary, module);
        state.refreshedAt = now;
        state.failedAt = null;
        state.error = null;
    }

    /**
     * Records that listing {@code vocabulary} failed: its terms stay as they were.
     */
    @Transactional
    public void saveFailure(Vocabulary vocabulary, String module, Instant now, String error)
    {
        TermVocabularyEntity state = this.vocabulary(vocabulary, module);
        state.failedAt = now;
        state.error = error;
    }

    /**
     * @return whether {@code vocabulary} has terms listed
     */
    @Transactional
    public boolean listsAny(Vocabulary vocabulary)
    {
        return this.getEntityManager()
            .createQuery("SELECT count(t) FROM TermEntity t WHERE t.vocabulary = :vocabulary AND t.unlistedAt IS NULL", Long.class)
            .setParameter("vocabulary", vocabulary.prefix())
            .getSingleResult() > 0;
    }

    /**
     * Unlists the terms of the vocabularies no module declares any more, e.g. one whose extension was removed, once no
     * listing held them for {@code unlistedAfter}: till then they go stale, as assets and configurations may still name
     * them. Wombat terms, which no module lists, are kept.
     */
    @Transactional
    public void unlistUndeclared(Collection<Vocabulary> declared, Instant now, Duration unlistedAfter)
    {
        List<String> prefixes = declared.stream().map(Vocabulary::prefix).toList();
        Query update = this.getEntityManager()
            .createQuery("UPDATE TermEntity t SET t.unlistedAt = :now WHERE t.unlistedAt IS NULL AND t.listedAt < :since" + (prefixes.isEmpty() ? "" : " AND t.vocabulary NOT IN :declared"))
            .setParameter("now", now)
            .setParameter("since", now.minus(unlistedAfter));
        if (!prefixes.isEmpty())
            update.setParameter("declared", prefixes);
        update.executeUpdate();
    }

    /**
     * @return what a reconciliation run reads (D17): every term of {@code format} a module ever listed, unlisted ones
     *         included, so that a source dropping a term doesn't move its anchor; the wombat terms aside
     */
    @Transactional
    public List<TermEntry> inputs(TermFormat format)
    {
        return this.getEntityManager()
            .createQuery("FROM TermEntity t WHERE t.format = :format AND t.vocabulary <> :wombat", TermEntity.class)
            .setParameter("format", format.format())
            .setParameter("wombat", Vocabulary.WOMBAT.prefix())
            .getResultStream()
            .map(this::entry)
            .toList();
    }

    /**
     * @return the entry of a listed term, empty when no listing holds it
     */
    @Transactional
    public Optional<TermEntry> entry(TermFormat format, String term)
    {
        return Optional.ofNullable(this.entityManager.find(TermEntity.class, new TermEntity.Key(format.format(), term)))
            .filter(entity -> entity.unlistedAt == null)
            .map(this::entry);
    }

    /**
     * @return the entries of the listed {@code terms}, by term; those no listing holds left out
     */
    @Transactional
    public Map<String, TermEntry> entries(TermFormat format, Collection<String> terms)
    {
        if (terms.isEmpty())
            return Map.of();
        return this.getEntityManager()
            .createQuery("FROM TermEntity t WHERE t.format = :format AND t.term IN :terms AND t.unlistedAt IS NULL", TermEntity.class)
            .setParameter("format", format.format())
            .setParameter("terms", terms)
            .getResultStream()
            .collect(Collectors.toMap(entity -> entity.term, this::entry));
    }

    /**
     * @return the wombat term each of {@code entries} links to, by term as written; those linking to none left out
     */
    @Transactional
    public Map<String, String> heads(Collection<TermEntry> entries)
    {
        Map<String, String> heads = new HashMap<>();
        entries.stream()
            .collect(Collectors.groupingBy(entry -> TermFormat.of(entry.term().getClass()).map(TermFormat::format).orElse(""), Collectors.mapping(entry -> entry.term().value(), Collectors.toList())))
            .forEach((format, terms) -> this.getEntityManager()
                .createQuery("SELECT l.term, l.head FROM TermLinkEntity l WHERE l.format = :format AND l.term IN :terms", Object[].class)
                .setParameter("format", format)
                .setParameter("terms", terms)
                .getResultStream()
                .forEach(row -> heads.put((String) row[0], (String) row[1])));
        return heads;
    }

    /**
     * @return the listed terms of {@code format} whose key is {@code key}, ignoring case, wombat ones first (D10)
     */
    @Transactional
    public List<TermEntry> byKey(TermFormat format, String key)
    {
        return this.getEntityManager()
            .createQuery(
                "FROM TermEntity t WHERE t.format = :format AND lower(t.key) = :key AND t.unlistedAt IS NULL ORDER BY CASE WHEN t.vocabulary = :wombat THEN 0 ELSE 1 END, t.term",
                TermEntity.class
            )
            .setParameter("format", format.format())
            .setParameter("key", key.toLowerCase(Locale.ROOT))
            .setParameter("wombat", Vocabulary.WOMBAT.prefix())
            .getResultStream()
            .map(this::entry)
            .toList();
    }

    /**
     * @return the listed terms {@code query} matches, the page it asks for, with how many match in all
     */
    @Transactional
    public TermPage search(TermQuery query)
    {
        Map<String, Object> parameters = new LinkedHashMap<>();
        String where = this.where(query, parameters);
        Query count = this.getEntityManager().createNativeQuery("SELECT count(*) FROM terms WHERE " + where);
        parameters.forEach(count::setParameter);
        long total = ((Number) count.getSingleResult()).longValue();

        Query page = this.getEntityManager().createNativeQuery("SELECT " + COLUMNS + " FROM terms WHERE " + where + " ORDER BY " + this.orderBy(query, parameters), TermEntity.class);
        parameters.forEach(page::setParameter);
        @SuppressWarnings("unchecked")
        List<TermEntity> entities = page.setFirstResult(query.offset()).setMaxResults(query.limit()).getResultList();
        return new TermPage(total, entities.stream().map(this::entry).toList());
    }

    /**
     * @return for each vocabulary listed at least once, and the wombat one once it has terms, its state and how many of its
     *         terms are listed per format
     */
    @Transactional
    public Map<String, VocabularyRow> vocabularies()
    {
        Map<String, Map<String, Long>> counts = new HashMap<>();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = this.getEntityManager()
            .createNativeQuery("SELECT vocabulary, format, count(*) FROM terms WHERE unlisted_at IS NULL GROUP BY vocabulary, format ORDER BY vocabulary, format")
            .getResultList();
        for (Object[] row : rows)
            counts.computeIfAbsent((String) row[0], vocabulary -> new LinkedHashMap<>()).put((String) row[1], ((Number) row[2]).longValue());
        Map<String, VocabularyRow> vocabularies = this.getEntityManager()
            .createQuery("FROM TermVocabularyEntity v", TermVocabularyEntity.class)
            .getResultStream()
            .collect(Collectors.toMap(
                state -> state.vocabulary,
                state -> new VocabularyRow(state.module, counts.getOrDefault(state.vocabulary, Map.of()), state.refreshedAt, state.failedAt, state.error)
            ));
        /* the wombat vocabulary, which no module lists: as of the last run that wrote it */
        Optional.ofNullable(counts.get(Vocabulary.WOMBAT.prefix())).ifPresent(wombat -> vocabularies.put(Vocabulary.WOMBAT.prefix(), new VocabularyRow(null, wombat, this.lastRun(), null, null)));
        return vocabularies;
    }

    private Instant lastRun()
    {
        return this.getEntityManager()
            .createQuery("SELECT max(r.finishedAt) FROM TermReconciliationEntity r WHERE r.error IS NULL", Instant.class)
            .getSingleResult();
    }

    private String where(TermQuery query, Map<String, Object> parameters)
    {
        List<String> conditions = new ArrayList<>(List.of("unlisted_at IS NULL"));
        if (query.format() != null)
        {
            conditions.add("format = :format");
            parameters.put("format", query.format().format());
        }
        if (query.vocabulary() != null)
        {
            conditions.add("vocabulary = :vocabulary");
            parameters.put("vocabulary", query.vocabulary().prefix());
        }
        String text = needle(query.text());
        if (!text.isEmpty())
        {
            conditions.add("(lower(term) LIKE :contains ESCAPE '\\' OR lower(name) LIKE :contains ESCAPE '\\')");
            parameters.put("contains", "%" + escape(text) + "%");
        }
        if (query.has() != null)
            conditions.add(this.dialect.text("metadata", query.has(), "type") + " IS NOT NULL");
        if (query.linked() != null)
            conditions.add((query.linked() ? "" : "NOT ") + "EXISTS (SELECT 1 FROM term_links l WHERE l.format = terms.format AND l.term = terms.term)");
        return String.join(" AND ", conditions);
    }

    private String orderBy(TermQuery query, Map<String, Object> parameters)
    {
        String direction = query.descending() ? " DESC" : " ASC";
        String ties = "lower(term_key), vocabulary, term";
        return switch (query.sort().by())
        {
            case KEY -> {
                String text = needle(query.text());
                if (text.isEmpty())
                    yield "lower(term_key)" + direction + ", vocabulary, term";
                parameters.put("starts", escape(text) + "%");
                parameters.put("first", Vocabulary.WOMBAT.prefix());
                /* a wombat term first: the one resolution goes through */
                yield "CASE WHEN vocabulary = :first THEN 0 ELSE 1 END, "
                    + "CASE WHEN lower(term_key) LIKE :starts ESCAPE '\\' OR lower(term) LIKE :starts ESCAPE '\\' THEN 0 ELSE 1 END, "
                    + "lower(term_key)" + direction + ", vocabulary, term";
            }
            case NAME -> "name IS NULL, lower(name)" + direction + ", " + ties;
            case VOCABULARY -> "vocabulary" + direction + ", " + ties;
            case METADATA -> {
                String number = this.number(query.sort().metadataKey());
                String text = this.textValue(query.sort().metadataKey());
                yield "(" + number + ") IS NULL AND (" + text + ") IS NULL, " + number + direction + ", " + text + direction + ", " + ties;
            }
        };
    }

    /* shortcut: prices sort in USD only, the currency every catalog quotes today; others sort last */
    private String number(String key)
    {
        String type = this.dialect.text("metadata", key, "type");
        return "CASE " + type
            + " WHEN 'numeric' THEN CAST(" + this.dialect.text("metadata", key, "value") + " AS DOUBLE PRECISION)"
            + " WHEN 'numeric-range' THEN CAST(" + this.dialect.text("metadata", key, "min") + " AS DOUBLE PRECISION)"
            + " WHEN 'price' THEN CAST(" + this.dialect.text("metadata", key, "money", "USD") + " AS DOUBLE PRECISION)"
            + " END";
    }

    /* ISO-8601 timestamps sort in time as text */
    private String textValue(String key)
    {
        String type = this.dialect.text("metadata", key, "type");
        return "CASE WHEN " + type + " IN ('text', 'timestamp') THEN " + this.dialect.text("metadata", key, "value") + " END";
    }

    private TermVocabularyEntity vocabulary(Vocabulary vocabulary, String module)
    {
        TermVocabularyEntity state = this.entityManager.find(TermVocabularyEntity.class, vocabulary.prefix());
        if (state == null)
        {
            state = new TermVocabularyEntity();
            state.vocabulary = vocabulary.prefix();
            state.module = module;
            this.entityManager.persist(state);
        }
        state.module = module;
        return state;
    }

    private TermEntry entry(TermEntity entity)
    {
        TermFormat format = TermFormat.of(entity.format).orElseThrow(() -> new IllegalStateException("Unknown term format " + entity.format + " in the terms table"));
        try {
            return new TermEntry(format.read(entity.term), entity.name, this.mapper.readerFor(METADATA).readValue(entity.metadata));
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read the metadata of term " + entity.term, e);
        }
    }

    private String write(Map<String, MetadataValue> metadata)
    {
        try {
            return this.mapper.writerFor(METADATA).writeValueAsString(metadata);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write metadata as JSON", e);
        }
    }

    private static String needle(String text)
    {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }

    private static String escape(String text)
    {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /**
     * A vocabulary's latest listing, as the catalog serves it.
     *
     * @param module      the module declaring it
     * @param counts      how many of its terms are listed, per format
     * @param refreshedAt when it was last listed, null before
     * @param failedAt    when its latest listing failed, null when it succeeded
     * @param error       why, null when it succeeded
     */
    public record VocabularyRow(
        String module,
        Map<String, Long> counts,
        Instant refreshedAt,
        Instant failedAt,
        String error
    ) {}
}
