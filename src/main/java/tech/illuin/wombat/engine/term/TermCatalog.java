package tech.illuin.wombat.engine.term;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.Term;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.persistence.TermRepository.VocabularyRow;
import tech.illuin.wombat.engine.term.persistence.TermRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The terms the modules know, as their referentials last listed them, kept in the database: listing may call a module's
 * system, so requests read what the last {@link #refresh()} wrote rather than waiting for it. A term no listing held for
 * {@link #UNLISTED_AFTER} counts as unlisted, a vocabulary no module declares any more included: searches and entries
 * skip it, and its row stays.
 */
public class TermCatalog implements AutoCloseable
{
    /* By module name, in the order of the modules */
    private final Map<String, Referential> referentials;
    private final TermRepository repository;
    private final Clock clock;

    /** How long a term may miss the listings before it counts as unlisted: a listing failing for one author or provider only leaves its terms out. */
    public static final Duration UNLISTED_AFTER = Duration.ofDays(3);

    private static final Logger logger = LoggerFactory.getLogger(TermCatalog.class);

    public TermCatalog(Map<String, Referential> referentials, TermRepository repository)
    {
        this(referentials, repository, Clock.systemUTC());
    }

    public TermCatalog(Map<String, Referential> referentials, TermRepository repository, Clock clock)
    {
        this.referentials = Collections.unmodifiableMap(new LinkedHashMap<>(referentials));
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * @return the catalog of the referentials of {@code modules}, built with {@code services}
     */
    public static TermCatalog of(List<WombatModule> modules, WombatServices services, TermRepository repository)
    {
        Map<String, Referential> referentials = new LinkedHashMap<>();
        for (WombatModule module : modules)
            module.referential().ifPresent(factory -> referentials.put(module.type().name(), factory.create(services)));
        return new TermCatalog(referentials, repository);
    }

    /**
     * @return the vocabulary {@code module} declares, empty when it declares none
     */
    public Optional<Vocabulary> vocabulary(String module)
    {
        return Optional.ofNullable(this.referentials.get(module)).map(Referential::vocabulary);
    }

    /**
     * Lists the entries of every referential again. One failing, or listing nothing where it listed terms before, keeps
     * the entries it listed last time, and says why. The terms of a vocabulary no module declares any more are unlisted.
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void refresh()
    {
        this.repository.unlistUndeclared(this.referentials.values().stream().map(Referential::vocabulary).toList(), this.clock.instant(), UNLISTED_AFTER);
        this.referentials.forEach((module, referential) -> {
            Vocabulary vocabulary = referential.vocabulary();
            try {
                List<TermEntry> listed = List.copyOf(referential.entries());
                Instant now = this.clock.instant();
                if (listed.isEmpty() && this.repository.listsAny(vocabulary))
                {
                    this.repository.saveFailure(vocabulary, module, now, "Listed no terms, where it listed some before");
                    logger.warn("Module {} listed no terms of vocabulary {}, keeping those listed before", module, vocabulary);
                    return;
                }
                this.repository.saveListing(vocabulary, module, listed, now, UNLISTED_AFTER);
                logger.info("Listed {} term(s) of vocabulary {} from module {}", listed.size(), vocabulary, module);
            }
            catch (RuntimeException e) {
                this.repository.saveFailure(vocabulary, module, this.clock.instant(), e.getMessage());
                logger.warn("Could not list the terms of module {}, keeping those listed before: {}", module, e.getMessage(), e);
            }
        });
    }

    /**
     * @return the listed entries {@code query} matches, from its offset, at most its limit; with how many match in all
     */
    public TermPage search(TermQuery query)
    {
        return this.repository.search(query);
    }

    /**
     * @return the entry of {@code term}, empty when no listing holds it
     */
    public Optional<TermEntry> entry(Term term)
    {
        return TermFormat.of(term.getClass()).flatMap(format -> this.repository.entry(format, term.value()));
    }

    /**
     * @return the wombat term each of {@code entries} links to, by term as written
     */
    public Map<String, String> heads(List<TermEntry> entries)
    {
        return this.repository.heads(entries);
    }

    /**
     * @return the vocabulary of each module declaring one, with what its last listing got, and the wombat vocabulary the
     *         reconciliation generates once it has terms: those listing the most terms first
     */
    public List<VocabularyState> vocabularies()
    {
        Map<String, VocabularyRow> rows = this.repository.vocabularies();
        Stream<VocabularyState> wombat = Optional.ofNullable(rows.get(Vocabulary.WOMBAT.prefix())).stream()
            .map(row -> new VocabularyState(Vocabulary.WOMBAT, null, row.counts().values().stream().mapToLong(Long::longValue).sum(), ordered(row.counts()), row.refreshedAt(), null, null));
        Stream<VocabularyState> modules = this.referentials.entrySet().stream()
            .map(declared -> {
                Vocabulary vocabulary = declared.getValue().vocabulary();
                VocabularyRow row = rows.getOrDefault(vocabulary.prefix(), new VocabularyRow(declared.getKey(), Map.of(), null, null, null));
                Map<String, Long> counts = ordered(row.counts());
                return new VocabularyState(
                    vocabulary,
                    declared.getKey(),
                    counts.values().stream().mapToLong(Long::longValue).sum(),
                    counts,
                    row.refreshedAt(),
                    row.failedAt(),
                    row.error()
                );
            });
        return Stream.concat(modules, wombat)
            .sorted(Comparator.comparingLong(VocabularyState::total).reversed())
            .toList();
    }

    /* the counts in the order of the formats */
    private static Map<String, Long> ordered(Map<String, Long> counts)
    {
        Map<String, Long> ordered = new LinkedHashMap<>();
        for (TermFormat format : TermFormat.values())
            Optional.ofNullable(counts.get(format.format())).ifPresent(count -> ordered.put(format.format(), count));
        return ordered;
    }

    /* A referential failing to close must not prevent closing the others */
    @Override
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void close()
    {
        for (Referential referential : this.referentials.values())
        {
            if (!(referential instanceof AutoCloseable closeable))
                continue;

            try {
                closeable.close();
            }
            catch (Exception e) {
                logger.error("Could not close the referential of vocabulary {}: {}", referential.vocabulary(), e.getMessage(), e);
            }
        }
    }
}
