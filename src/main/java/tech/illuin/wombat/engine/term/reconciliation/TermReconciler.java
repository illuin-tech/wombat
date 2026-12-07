package tech.illuin.wombat.engine.term.reconciliation;

import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.reconciliation.RunContext.Reason;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.FormatResult;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;
import tech.illuin.wombat.engine.term.reconciliation.result.Unlinked;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Runs the pipelines over the listed terms of each format: pure, so that the same terms give the same anchors (D6, D17).
 */
public final class TermReconciler
{
    private final ReconciliationPipelines pipelines;
    private final List<String> namePriority;

    /** Whose name an anchor takes, first vocabulary first */
    public static final List<String> NAME_PRIORITY = List.of("modelsdev", "openmodels", "openrouter", "ecologits", "hf", "boavizta");

    /**
     * @param pipelines    the pipeline of each type of term the rules cover (C24)
     * @param namePriority whose name an anchor takes
     */
    public TermReconciler(ReconciliationPipelines pipelines, List<String> namePriority)
    {
        this.pipelines = Objects.requireNonNull(pipelines, "pipelines cannot be null");
        this.namePriority = List.copyOf(namePriority);
    }

    /**
     * @return the reconciler of model providers and models, with the pipelines of {@link ReconciliationPipelines#standard()}
     */
    public static TermReconciler standard()
    {
        return new TermReconciler(ReconciliationPipelines.standard(), NAME_PRIORITY);
    }

    public ReconciliationPipelines pipelines()
    {
        return this.pipelines;
    }

    /**
     * @param format  the format of {@code entries}
     * @param entries the listed terms of that format
     * @return the anchors and links of the format, empty for a format no pipeline covers
     */
    public FormatResult reconcile(TermFormat format, Collection<TermEntry> entries)
    {
        Optional<RulePipeline> pipeline = this.pipelines.of(format);
        if (pipeline.isEmpty())
            return new FormatResult(List.of(), Map.of(), List.of(), List.of());
        RunContext context = new RunContext(entries.stream().map(Candidate::new).toList(), this.namePriority);
        pipeline.get().apply(context);
        return new FormatResult(
            context.anchors.stream().sorted(Comparator.comparing((Anchor anchor) -> anchor.key)).toList(),
            unlinked(context),
            context.traces(),
            context.flags
        );
    }

    /* the terms no anchor holds, by reason: what the rules listed, else a group no second vocabulary lists */
    private static Map<String, List<Unlinked>> unlinked(RunContext context)
    {
        Set<String> linked = context.anchors.stream().flatMap(Anchor::allLinks).map(Link::term).collect(Collectors.toSet());
        Set<String> listed = context.lists.values().stream().flatMap(List::stream).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, List<String>> lists = new LinkedHashMap<>(context.lists);
        lists.put("single-vocabulary group", context.entries.stream().map(Candidate::term).filter(term -> !linked.contains(term) && !listed.contains(term)).toList());
        Map<String, List<Unlinked>> unlinked = new LinkedHashMap<>();
        lists.forEach((reason, terms) -> unlinked.put(reason, terms.stream().map(term -> unlinked(context, term)).toList()));
        return unlinked;
    }

    /* a term with the others of its group, and the rule that left it unlinked, else the one that joined it there */
    private static Unlinked unlinked(RunContext context, String term)
    {
        List<Candidate> group = context.members.getOrDefault(context.groups.find(term), List.of());
        Reason reason = context.unlinkedBy.getOrDefault(term, context.reasons.get(term));
        return new Unlinked(
            term,
            group.stream().map(Candidate::term).filter(other -> !other.equals(term)).toList(),
            reason == null ? null : reason.rule(),
            reason == null ? null : reason.why()
        );
    }
}
