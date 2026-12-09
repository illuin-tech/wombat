package tech.illuin.wombat.engine.term.reconciliation;

import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.FormatResult;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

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
            return new FormatResult(List.of(), List.of(), List.of());
        RunContext context = new RunContext(entries.stream().map(Candidate::new).toList(), this.namePriority);
        pipeline.get().apply(context);
        return new FormatResult(
            context.anchors.stream().sorted(Comparator.comparing((Anchor anchor) -> anchor.key)).toList(),
            context.traces(),
            context.flags
        );
    }
}
