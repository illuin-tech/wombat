package tech.illuin.wombat.engine.term.reconciliation;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.UnionGuard.Verdict;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;
import tech.illuin.wombat.engine.term.reconciliation.tools.UnionFind;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The state of one run over the terms of one format, data only: what the rules of its {@link RulePipeline} read and
 * change, in order. Its collections are open to the rules on purpose, so that a rule says plainly what it does.
 * <p>
 * It holds what every format's rules share: the terms, their groups, the anchors and links, the flags and traces. What
 * only one format's rules share, e.g. how model keys read or which terms are copies, is a state its pipeline attaches,
 * read with {@link #state(Class)}.
 */
public final class RunContext
{
    /** The terms of the format, by vocabulary then key */
    public final List<Candidate> entries;
    public final Map<String, Candidate> byTerm;
    /** By term as written, lowercase */
    public final Map<String, Candidate> termLower;
    /** By key, lowercase: a key several vocabularies use */
    public final Map<String, List<Candidate>> keyLower;

    /** Whose name an anchor takes, first vocabulary first */
    public final List<String> namePriority;

    /** The terms the sort rules haven't set aside: once they are done, the terms the group rules join */
    public List<Candidate> roots;
    public final Map<String, List<Candidate>> members;
    public final UnionFind groups;
    /** Why each term joined its group: the first rule that did */
    public final Map<String, Reason> reasons;
    public final List<UnionGuard> guards;

    public final List<Anchor> anchors;
    /** The terms of each anchor's group, by anchor */
    public final Map<Anchor, List<Candidate>> groupOf;
    /** The anchors a rule placed whole, which later link rules skip */
    public final Set<Anchor> placed;

    public final List<Flag> flags;
    /* what one pipeline's rules share, e.g. the models' key reading: by its type */
    private final Map<Class<?>, PipelineState> states;
    private final Map<String, RuleInfo> rules;
    private final Map<String, Stage> stages;
    private final Map<String, Map<String, Object>> settings;
    private final Map<String, Map<Object, String>> traces;

    /** The flag category of a variant left unlinked, as what it varies holds no wombat term */
    public static final String UNLINKED_VARIANT = "Variant of an unlinked term";
    /** The flag category of a group left unlinked, as too few vocabularies list it */
    public static final String TOO_FEW_VOCABULARIES = "Too few vocabularies";

    public RunContext(Collection<Candidate> entries, List<String> namePriority)
    {
        this.entries = entries.stream().sorted(Comparator.comparing(Candidate::vocabulary).thenComparing(Candidate::key)).toList();
        this.byTerm = index(this.entries, Candidate::term);
        this.termLower = index(this.entries, term -> term.term().toLowerCase(Locale.ROOT));
        this.keyLower = this.entries.stream().collect(Collectors.groupingBy(term -> term.key().toLowerCase(Locale.ROOT), LinkedHashMap::new, Collectors.toList()));
        this.namePriority = List.copyOf(namePriority);
        this.roots = new ArrayList<>(this.entries);
        this.members = new HashMap<>();
        this.groups = new UnionFind();
        this.reasons = new HashMap<>();
        this.guards = new ArrayList<>();
        this.anchors = new ArrayList<>();
        this.groupOf = new IdentityHashMap<>();
        this.placed = Collections.newSetFromMap(new IdentityHashMap<>());
        this.flags = new ArrayList<>();
        this.states = new HashMap<>();
        this.rules = new LinkedHashMap<>();
        this.stages = new HashMap<>();
        this.settings = new LinkedHashMap<>();
        this.traces = new LinkedHashMap<>();
    }

    /**
     * @return the state of type {@code type} the pipeline attached
     * @throws IllegalStateException when the pipeline attached none, e.g. a model rule in another format's pipeline
     */
    public <S extends PipelineState> S state(Class<S> type)
    {
        Object state = this.states.get(type);
        if (state == null)
            throw new IllegalStateException("the pipeline gives no " + type.getSimpleName() + ": its rules belong to another format");
        return type.cast(state);
    }

    void attach(PipelineState state)
    {
        this.states.put(state.getClass(), state);
    }

    void register(Map<Stage, List<TermRule>> pipeline)
    {
        pipeline.forEach((stage, rules) -> rules.forEach(rule -> {
            this.rules.put(rule.info().id(), rule.info());
            this.stages.put(rule.info().id(), stage);
            this.settings.put(rule.info().id(), rule.settings());
            this.traces.put(rule.info().id(), new LinkedHashMap<>());
        }));
    }

    /* the roots the sort rules left, a group each, for the group rules */
    void group()
    {
        for (Candidate term : this.roots)
            this.members.put(term.term(), new ArrayList<>(List.of(term)));
    }

    /**
     * Records that {@code rule} applied to {@code target}, a term or an anchor: the first reason given is kept.
     */
    public void hit(String rule, Object target, String why)
    {
        this.traces.get(rule).putIfAbsent(target, why == null ? "" : why);
    }

    /**
     * @return {@code rule} as links and flags name it, e.g. "R2a Same key and date: …"
     */
    public String label(String rule, String why)
    {
        return rule + " " + this.rules.get(rule).name() + (why == null || why.isEmpty() ? "" : ": " + why);
    }

    /**
     * Leaves {@code terms} unlinked, flagged under {@code category} with what {@code rule} says of them; unlike
     * {@link #flag}, it counts as nothing the rule applied to.
     */
    public void unlink(String rule, String category, String why, List<String> terms)
    {
        this.flags.add(new Flag(rule, category, Severity.INFO, why, terms, List.of()));
    }

    /**
     * Leaves the terms of a group too few vocabularies list unlinked, flagged with those vocabularies and the rules that
     * grouped them.
     */
    public void unlinkGroup(String rule, List<Candidate> group)
    {
        String listed = group.stream().map(Candidate::vocabulary).distinct().collect(Collectors.joining(", "));
        String grouped = group.stream()
            .map(term -> this.reasons.get(term.term()))
            .filter(Objects::nonNull)
            .map(Reason::rule)
            .distinct()
            .collect(Collectors.joining(", "));
        this.unlink(rule, TOO_FEW_VOCABULARIES, "listed by " + listed + " only" + (grouped.isEmpty() ? "" : ", grouped by " + grouped), group.stream().map(Candidate::term).toList());
    }

    public void flag(String rule, String category, Severity severity, String note, List<String> terms, List<String> anchors)
    {
        this.flags.add(new Flag(rule, category, severity, note, terms, anchors));
        for (String target : terms.isEmpty() ? anchors : terms)
            this.hit(rule, target, note);
    }

    /**
     * @return a link of {@code term}, placed by {@code rule}, naming the rule that joined it to its group when another
     */
    public Link link(String rule, String term, Kind kind, String why, VariantRelation relation)
    {
        this.hit(rule, term, why);
        Reason reason = this.reasons.get(term);
        boolean joined = reason != null && !reason.rule().equals(rule);
        return new Link(term, kind, relation, rule, why, joined ? reason.rule() : null, joined ? reason.why() : null);
    }

    /**
     * Joins the groups of two terms unless a guard refuses.
     *
     * @return whether they are one group
     */
    public boolean union(Candidate a, Candidate b, String rule, String why)
    {
        String ra = this.groups.find(a.term());
        String rb = this.groups.find(b.term());
        if (ra.equals(rb))
            return true;
        List<Candidate> xs = this.members.get(ra);
        List<Candidate> ys = this.members.get(rb);
        /* a term set aside before grouping, a moving alias or a structural variant, joins no group */
        if (xs == null || ys == null)
            return false;
        List<Runnable> notes = new ArrayList<>();
        for (UnionGuard guard : this.guards)
        {
            Verdict verdict = guard.check(xs, ys, this.label(rule, why));
            if (verdict.refused())
                return false;
            if (verdict.note() != null)
                notes.add(verdict.note());
        }
        this.groups.union(ra, rb);
        List<Candidate> joined = new ArrayList<>(xs);
        joined.addAll(ys);
        this.members.put(this.groups.find(ra), joined);
        for (Candidate term : List.of(a, b))
        {
            if (this.reasons.containsKey(term.term()))
                continue;
            this.reasons.put(term.term(), new Reason(rule, why));
            this.hit(rule, term.term(), why);
        }
        notes.forEach(Runnable::run);
        return true;
    }

    /**
     * @return the groups of the roots, in the order of their first term
     */
    public Collection<List<Candidate>> rootGroups()
    {
        return this.roots.stream().collect(Collectors.groupingBy(term -> this.groups.find(term.term()), LinkedHashMap::new, Collectors.toList())).values();
    }

    /**
     * @return each linked term with its anchor, a top anchor or one of its variant anchors, in the anchors' order
     */
    public Map<String, Placement> placements()
    {
        Map<String, Placement> placements = new LinkedHashMap<>();
        for (Anchor top : this.anchors)
        {
            for (Link link : top.members)
                placements.put(link.term(), new Placement(top, top, link));
            for (Anchor child : top.children)
                for (Link link : child.members)
                    placements.put(link.term(), new Placement(top, child, link));
        }
        return placements;
    }

    public List<Candidate> same(Anchor anchor)
    {
        return anchor.members.stream().filter(Link::same).map(link -> this.byTerm.get(link.term())).toList();
    }

    public static long vocabularies(Collection<Candidate> terms)
    {
        return terms.stream().map(Candidate::vocabulary).distinct().count();
    }

    /**
     * @return the most common of {@code values}, the first alphabetically on a tie
     */
    public static String mostCommon(Collection<String> values)
    {
        Map<String, Long> counts = values.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        return counts.entrySet().stream()
            .min(Comparator.<Map.Entry<String, Long>>comparingLong(entry -> -entry.getValue()).thenComparing(Map.Entry::getKey))
            .map(Map.Entry::getKey)
            .orElseThrow();
    }

    /**
     * @return the name of the first vocabulary of {@link #namePriority} naming one of {@code terms}, its author prefix
     *         cut ("Anthropic: Claude Sonnet 4.5"); null when none does
     */
    public String name(Collection<Candidate> terms)
    {
        for (String vocabulary : this.namePriority)
        {
            Optional<String> name = terms.stream().filter(term -> term.vocabulary().equals(vocabulary) && term.name() != null).map(Candidate::name).findFirst();
            if (name.isPresent())
                return name.get().replaceFirst("^[^:]+:\\s*", "");
        }
        return null;
    }

    /**
     * @return each rule with what it applied to, its anchors keyed as the run left them
     */
    public List<RuleTrace> traces()
    {
        return this.rules.values().stream()
            .map(info -> {
                Map<String, String> targets = new LinkedHashMap<>();
                this.traces.get(info.id()).forEach((target, why) -> targets.putIfAbsent(target.toString(), why));
                return new RuleTrace(info, this.stages.get(info.id()), this.settings.get(info.id()), targets);
            })
            .toList();
    }

    private static Map<String, Candidate> index(List<Candidate> terms, Function<Candidate, String> key)
    {
        Map<String, Candidate> index = new HashMap<>();
        for (Candidate term : terms)
            index.putIfAbsent(key.apply(term), term);
        return index;
    }

    /**
     * @param rule the id of the rule
     * @param why  what it says, empty when nothing
     */
    public record Reason(String rule, String why) {}

    /**
     * @param top    the top anchor
     * @param anchor the anchor holding the link, the top one or one of its variant anchors
     * @param link   the term's link
     */
    public record Placement(Anchor top, Anchor anchor, Link link) {}
}
