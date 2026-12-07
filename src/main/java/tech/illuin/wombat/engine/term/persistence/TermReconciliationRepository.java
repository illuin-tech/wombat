package tech.illuin.wombat.engine.term.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
import tech.illuin.wombat.engine.term.reconciliation.result.PlacedBy;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;
import tech.illuin.wombat.engine.term.reconciliation.result.Unlinked;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage.Category;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage;
import tech.illuin.wombat.engine.term.reconciliation.run.FormatKpis;
import tech.illuin.wombat.engine.term.reconciliation.run.RunDetails;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The reconciliation runs: each with its figures, the latest with what it did, for the report; and how the links leave
 * each vocabulary's terms.
 */
@ApplicationScoped
public class TermReconciliationRepository extends Repository<TermReconciliationEntity, Instant>
{
    private final ObjectMapper mapper;

    private static final TypeReference<Map<String, List<RuleTrace>>> RULES = new TypeReference<>() {};
    private static final TypeReference<Map<String, List<Flag>>> FLAGS = new TypeReference<>() {};
    private static final TypeReference<Map<String, Map<String, List<Unlinked>>>> UNLINKED = new TypeReference<>() {};
    private static final TypeReference<List<FormatKpis>> KPIS = new TypeReference<>() {};

    /* a term's category, as Coverage counts it: the link it has, if any */
    private static final String CATEGORY = "CASE WHEN l.term IS NULL THEN 'UNLINKED' WHEN l.kind = 'same' THEN 'SAME' "
        + "WHEN l.relation = 'snapshot' THEN 'SNAPSHOT' ELSE 'VARIANT' END";
    private static final String LISTED = "FROM terms t LEFT JOIN term_links l ON l.format = t.format AND l.term = t.term "
        + "WHERE t.format = :format AND t.vocabulary <> :wombat AND t.unlisted_at IS NULL";

    @Inject
    public TermReconciliationRepository(ObjectMapper mapper)
    {
        super(TermReconciliationEntity.class);
        this.mapper = mapper;
    }

    public TermReconciliationRepository()
    {
        this(null);
    }

    /**
     * Logs a run; one that gives its details keeps them alone, the runs before keeping their figures only.
     *
     * @param details what it did, null when it failed
     */
    @Transactional
    public void log(TermReconciliationEntity run, RunDetails details)
    {
        if (details != null)
        {
            run.rules = this.write(details.rules());
            run.flags = this.write(details.flags());
            run.unlinked = this.write(details.unlinked());
            run.kpis = this.write(details.kpis());
            this.getEntityManager()
                .createQuery("UPDATE TermReconciliationEntity r SET r.rules = NULL, r.flags = NULL, r.unlinked = NULL WHERE r.startedAt <> :started")
                .setParameter("started", run.startedAt)
                .executeUpdate();
        }
        this.entityManager.merge(run);
    }

    /**
     * @return the latest run that gave its details, empty before any
     */
    @Transactional
    public Optional<TermReconciliationEntity> latest()
    {
        return this.getEntityManager()
            .createQuery("FROM TermReconciliationEntity r WHERE r.rules IS NOT NULL ORDER BY r.startedAt DESC", TermReconciliationEntity.class)
            .setMaxResults(1)
            .getResultStream()
            .findFirst();
    }

    /**
     * @return the runs, latest first
     */
    @Transactional
    public List<TermReconciliationEntity> history(int offset, int limit)
    {
        return this.getEntityManager()
            .createQuery("FROM TermReconciliationEntity r ORDER BY r.startedAt DESC", TermReconciliationEntity.class)
            .setFirstResult(offset)
            .setMaxResults(limit)
            .getResultList();
    }

    @Transactional
    public long runs()
    {
        return this.getEntityManager().createQuery("SELECT count(r) FROM TermReconciliationEntity r", Long.class).getSingleResult();
    }

    /**
     * @return how the listed terms of each vocabulary of {@code format} resolve, by vocabulary
     */
    @Transactional
    public List<Coverage> coverage(TermFormat format)
    {
        Query query = this.getEntityManager().createNativeQuery("SELECT t.vocabulary, " + CATEGORY + ", count(*) " + LISTED + " GROUP BY t.vocabulary, " + CATEGORY);
        query.setParameter("format", format.format()).setParameter("wombat", Vocabulary.WOMBAT.prefix());
        Map<String, long[]> counts = new TreeMap<>();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        for (Object[] row : rows)
            counts.computeIfAbsent((String) row[0], vocabulary -> new long[Category.values().length])[Category.valueOf((String) row[1]).ordinal()] = ((Number) row[2]).longValue();
        return counts.entrySet().stream()
            .map(entry -> {
                long[] by = entry.getValue();
                long total = by[0] + by[1] + by[2] + by[3];
                return new Coverage(entry.getKey(), total, by[Category.SAME.ordinal()], by[Category.SNAPSHOT.ordinal()], by[Category.VARIANT.ordinal()], by[Category.UNLINKED.ordinal()]);
            })
            .toList();
    }

    /**
     * @return a page of the listed terms of {@code vocabulary} a coverage figure counts, by key, with their link
     */
    @Transactional
    public CoveragePage covered(TermFormat format, Vocabulary vocabulary, Category category, int offset, int limit)
    {
        String where = LISTED + " AND t.vocabulary = :vocabulary AND " + CATEGORY + " = :category";
        Query count = this.getEntityManager().createNativeQuery("SELECT count(*) " + where);
        Query page = this.getEntityManager().createNativeQuery("SELECT t.term, t.name, l.head, l.relation, l.reason " + where + " ORDER BY lower(t.term_key), t.term");
        for (Query query : List.of(count, page))
        {
            query.setParameter("format", format.format())
                .setParameter("wombat", Vocabulary.WOMBAT.prefix())
                .setParameter("vocabulary", vocabulary.prefix())
                .setParameter("category", category.name());
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = page.setFirstResult(offset).setMaxResults(limit).getResultList();
        return new CoveragePage(
            ((Number) count.getSingleResult()).longValue(),
            rows.stream().map(row -> new CoveredTerm((String) row[0], (String) row[1], (String) row[2], (String) row[3], PlacedBy.read((String) row[4]))).toList()
        );
    }

    public Map<String, List<RuleTrace>> rules(TermReconciliationEntity run)
    {
        return this.read(run.rules, RULES);
    }

    public Map<String, List<Flag>> flags(TermReconciliationEntity run)
    {
        return this.read(run.flags, FLAGS);
    }

    public Map<String, Map<String, List<Unlinked>>> unlinked(TermReconciliationEntity run)
    {
        return this.read(run.unlinked, UNLINKED);
    }

    public List<FormatKpis> kpis(TermReconciliationEntity run)
    {
        return run.kpis == null ? List.of() : this.read(run.kpis, KPIS);
    }

    private String write(Object value)
    {
        try {
            return this.mapper.writeValueAsString(value);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("could not write a run's details: " + e.getMessage(), e);
        }
    }

    private <T> T read(String json, TypeReference<T> type)
    {
        try {
            return this.mapper.readValue(json == null ? "{}" : json, type);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read a run's details: " + e.getMessage(), e);
        }
    }

    /**
     * @param total how many terms the figure counts
     * @param terms the page asked for
     */
    public record CoveragePage(long total, List<CoveredTerm> terms) {}

    /**
     * @param term     as written
     * @param name     its name, null when its vocabulary gives none
     * @param head     the wombat term it links to, null when unlinked
     * @param relation a variant's relation, null otherwise
     * @param placedBy the rules that placed it, none when unlinked
     */
    public record CoveredTerm(String term, String name, String head, String relation, List<PlacedBy> placedBy) {}
}
