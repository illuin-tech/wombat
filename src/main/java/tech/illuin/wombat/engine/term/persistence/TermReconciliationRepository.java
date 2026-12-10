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
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
import tech.illuin.wombat.engine.term.reconciliation.result.PlacedBy;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage.Category;
import tech.illuin.wombat.engine.term.reconciliation.run.Coverage;
import tech.illuin.wombat.engine.term.reconciliation.run.FormatKpis;
import tech.illuin.wombat.engine.term.reconciliation.run.RunDetails;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The reconciliation runs: each with its figures, the latest with what it did, in rows the report reads a part at a
 * time; and how the links leave each vocabulary's terms.
 */
@ApplicationScoped
public class TermReconciliationRepository extends Repository<TermReconciliationEntity, Instant>
{
    private final ObjectMapper mapper;

    private static final TypeReference<List<FormatKpis>> KPIS = new TypeReference<>() {};
    private static final TypeReference<Map<String, Object>> SETTINGS = new TypeReference<>() {};

    /* rows per INSERT, their parameters well under SQLite's limit */
    private static final int CHUNK = 100;
    private static final String RULE_ROWS = "SELECT format, rule, name, description, stage, settings, applied FROM term_reconciliation_rules";
    private static final String FLAG_ROWS = "SELECT flag, rule, category, severity, note, kind, subject FROM term_reconciliation_flags";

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
     * Logs a run; one that gives its details replaces those of the run before, every run keeping its figures.
     *
     * @param details what it did, null when it failed
     */
    @Transactional
    public void log(TermReconciliationEntity run, RunDetails details)
    {
        if (details != null)
        {
            run.kpis = this.write(details.kpis());
            this.replace(details);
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
            .createQuery("FROM TermReconciliationEntity r WHERE r.kpis IS NOT NULL ORDER BY r.startedAt DESC", TermReconciliationEntity.class)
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

    /**
     * @return the rules of the latest run, by format, in the order they ran
     */
    @Transactional
    public Map<String, List<RuleRun>> rules()
    {
        Map<String, List<RuleRun>> rules = new LinkedHashMap<>();
        for (Object[] row : rows(this.getEntityManager().createNativeQuery(RULE_ROWS + " ORDER BY position")))
            rules.computeIfAbsent((String) row[0], _ -> new ArrayList<>()).add(this.rule(row));
        return rules;
    }

    /**
     * @return the rule {@code id} of the latest run, empty when it ran none of that id
     */
    @Transactional
    public Optional<RuleRun> rule(TermFormat format, String id)
    {
        Query query = this.getEntityManager().createNativeQuery(RULE_ROWS + " WHERE format = :format AND rule = :rule")
            .setParameter("format", format.format())
            .setParameter("rule", id);
        return rows(query).stream().findFirst().map(this::rule);
    }

    /**
     * @return a page of the terms and anchor keys the rule {@code id} of the latest run applied to, in order, each with
     *         what it said of it
     */
    @Transactional
    public Map<String, String> targets(TermFormat format, String id, int offset, int limit)
    {
        Query query = this.getEntityManager()
            .createNativeQuery("SELECT target, why FROM term_reconciliation_targets WHERE format = :format AND rule = :rule ORDER BY position")
            .setParameter("format", format.format())
            .setParameter("rule", id)
            .setFirstResult(offset)
            .setMaxResults(limit);
        return rows(query).stream().collect(Collectors.toMap(row -> (String) row[0], row -> (String) row[1], (first, _) -> first, LinkedHashMap::new));
    }

    /**
     * @return how many flags of the latest run each category holds, by severity, the categories in the order they were
     *         first raised
     */
    @Transactional
    public List<FlagCount> flagCounts(TermFormat format)
    {
        Query query = this.getEntityManager()
            .createNativeQuery("SELECT category, severity, count(*) FROM term_reconciliation_flags WHERE format = :format AND position = 0 GROUP BY category, severity ORDER BY min(flag)")
            .setParameter("format", format.format());
        return rows(query).stream().map(row -> new FlagCount((String) row[0], Severity.valueOf((String) row[1]), ((Number) row[2]).longValue())).toList();
    }

    /**
     * @param category the category of the flags, null for all of them
     * @return a page of the flags of the latest run, in the order they were raised
     */
    @Transactional
    public List<Flag> flags(TermFormat format, String category, int offset, int limit)
    {
        String page = "SELECT flag FROM term_reconciliation_flags WHERE format = :format AND position = 0"
            + (category == null ? "" : " AND category = :category") + " ORDER BY flag LIMIT :limit OFFSET :offset";
        Query query = this.getEntityManager().createNativeQuery(FLAG_ROWS + " WHERE format = :format AND flag IN (" + page + ") ORDER BY flag, position")
            .setParameter("format", format.format())
            .setParameter("limit", limit)
            .setParameter("offset", offset);
        if (category != null)
            query.setParameter("category", category);
        return flags(rows(query));
    }

    /**
     * @param terms   terms as written
     * @param anchors anchor keys
     * @return the flags of the latest run about any of {@code terms} or {@code anchors}, in the order they were raised
     */
    @Transactional
    public List<Flag> flagsAbout(TermFormat format, Collection<String> terms, Collection<String> anchors)
    {
        List<String> about = new ArrayList<>();
        if (!terms.isEmpty())
            about.add("kind = 'term' AND subject IN (:terms)");
        if (!anchors.isEmpty())
            about.add("kind = 'anchor' AND subject IN (:anchors)");
        if (about.isEmpty())
            return List.of();
        Query query = this.getEntityManager().createNativeQuery(
            FLAG_ROWS + " WHERE format = :format AND flag IN (SELECT flag FROM term_reconciliation_flags WHERE format = :format AND ("
                + String.join(" OR ", about) + ")) ORDER BY flag, position"
        );
        query.setParameter("format", format.format());
        if (!terms.isEmpty())
            query.setParameter("terms", terms);
        if (!anchors.isEmpty())
            query.setParameter("anchors", anchors);
        return flags(rows(query));
    }

    public List<FormatKpis> kpis(TermReconciliationEntity run)
    {
        return run.kpis == null ? List.of() : this.read(run.kpis, KPIS);
    }

    /* the latest run's details replace the run before's */
    private void replace(RunDetails details)
    {
        for (String table : List.of("term_reconciliation_rules", "term_reconciliation_targets", "term_reconciliation_flags"))
            this.getEntityManager().createNativeQuery("DELETE FROM " + table).executeUpdate();

        List<Object[]> rules = new ArrayList<>();
        List<Object[]> targets = new ArrayList<>();
        details.rules().forEach((format, traces) -> {
            for (RuleTrace trace : traces)
            {
                RuleInfo info = trace.info();
                String description = Objects.requireNonNullElse(info.description(), "");
                rules.add(new Object[] {format, rules.size(), info.id(), info.name(), description, trace.stage().name(), this.write(trace.settings()), trace.applied()});
                trace.targets().forEach((target, why) -> targets.add(new Object[] {format, info.id(), targets.size(), target, Objects.requireNonNullElse(why, "")}));
            }
        });
        List<Object[]> flags = new ArrayList<>();
        int flag = 0;
        for (Map.Entry<String, List<Flag>> format : details.flags().entrySet())
        {
            for (Flag raised : format.getValue())
            {
                List<String[]> about = Stream.concat(
                    raised.terms().stream().map(term -> new String[] {"term", term}),
                    raised.anchors().stream().map(anchor -> new String[] {"anchor", anchor})
                ).toList();
                if (about.isEmpty())
                    about = List.<String[]>of(new String[] {"none", ""});
                String note = Objects.requireNonNullElse(raised.note(), "");
                for (int position = 0; position < about.size(); position++)
                    flags.add(new Object[] {format.getKey(), flag, position, raised.rule(), raised.category(), raised.severity().name(), note, about.get(position)[0], about.get(position)[1]});
                flag++;
            }
        }

        this.insert("term_reconciliation_rules (format, position, rule, name, description, stage, settings, applied)", rules);
        this.insert("term_reconciliation_targets (format, rule, position, target, why)", targets);
        this.insert("term_reconciliation_flags (format, flag, position, rule, category, severity, note, kind, subject)", flags);
    }

    /* a run writes thousands of rows: a hundred per statement rather than one */
    private void insert(String into, List<Object[]> rows)
    {
        for (int from = 0; from < rows.size(); from += CHUNK)
        {
            List<Object[]> chunk = rows.subList(from, Math.min(rows.size(), from + CHUNK));
            int width = chunk.getFirst().length;
            String values = IntStream.range(0, chunk.size())
                .mapToObj(row -> IntStream.rangeClosed(1, width).mapToObj(column -> "?" + (row * width + column)).collect(Collectors.joining(", ", "(", ")")))
                .collect(Collectors.joining(", "));
            Query query = this.getEntityManager().createNativeQuery("INSERT INTO " + into + " VALUES " + values);
            for (int row = 0; row < chunk.size(); row++)
                for (int column = 0; column < width; column++)
                    query.setParameter(row * width + column + 1, chunk.get(row)[column]);
            query.executeUpdate();
        }
    }

    private RuleRun rule(Object[] row)
    {
        return new RuleRun(
            new RuleInfo((String) row[1], (String) row[2], (String) row[3]),
            Stage.valueOf((String) row[4]),
            this.read((String) row[5], SETTINGS),
            ((Number) row[6]).intValue()
        );
    }

    /* a flag per run of rows sharing its number, its terms and anchors in their order */
    private static List<Flag> flags(List<Object[]> rows)
    {
        Map<Integer, List<Object[]>> byFlag = rows.stream().collect(Collectors.groupingBy(row -> ((Number) row[0]).intValue(), LinkedHashMap::new, Collectors.toList()));
        return byFlag.values().stream()
            .map(about -> {
                Object[] flag = about.getFirst();
                return new Flag((String) flag[1], (String) flag[2], Severity.valueOf((String) flag[3]), (String) flag[4], subjects(about, "term"), subjects(about, "anchor"));
            })
            .toList();
    }

    private static List<String> subjects(List<Object[]> rows, String kind)
    {
        return rows.stream().filter(row -> kind.equals(row[5])).map(row -> (String) row[6]).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> rows(Query query)
    {
        return query.getResultList();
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
            return this.mapper.readValue(json, type);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read a run's details: " + e.getMessage(), e);
        }
    }

    /**
     * A rule of the latest run.
     *
     * @param info     the rule
     * @param stage    the stage its pipeline put it in
     * @param settings the parameters it was built with
     * @param applied  how many terms and anchors it applied to
     */
    public record RuleRun(RuleInfo info, Stage stage, Map<String, Object> settings, int applied) {}

    /**
     * @param category what the flags are about, e.g. "Veto"
     * @param severity their severity
     * @param count    how many flags of the category have it
     */
    public record FlagCount(String category, Severity severity, long count) {}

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
