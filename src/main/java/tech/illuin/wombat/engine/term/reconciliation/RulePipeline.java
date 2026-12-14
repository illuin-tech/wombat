package tech.illuin.wombat.engine.term.reconciliation;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The rules of one term format, run stage after stage over one context, each stage's in order, with the states they
 * share beyond what every format's rules do, e.g. how model keys read.
 */
public final class RulePipeline
{
    private final Map<Stage, List<TermRule>> stages;
    private final List<TermRule> rules;
    private final List<PipelineState.Factory> states;

    /**
     * @param stages the rules of each stage, in the order they run; the stages run in their own order
     * @param states what makes each state the rules share, at the start of each run
     */
    public RulePipeline(Map<Stage, List<TermRule>> stages, List<PipelineState.Factory> states)
    {
        Objects.requireNonNull(stages, "stages cannot be null");
        Map<Stage, List<TermRule>> ordered = new EnumMap<>(Stage.class);
        stages.forEach((stage, rules) -> ordered.put(stage, List.copyOf(rules)));
        this.stages = Collections.unmodifiableMap(ordered);
        this.rules = ordered.values().stream().flatMap(List::stream).toList();
        this.states = List.copyOf(states);
        if (this.rules.stream().map(rule -> rule.info().id()).distinct().count() != this.rules.size())
            throw new IllegalArgumentException("rule ids must be unique in a pipeline");
    }

    public Map<Stage, List<TermRule>> stages()
    {
        return this.stages;
    }

    /**
     * @return every rule, in the order they run
     */
    public List<TermRule> rules()
    {
        return this.rules;
    }

    /**
     * Runs each rule in turn over {@code context}, which keeps what each applied to; once the sort rules are done, the
     * terms they left are the roots, a group each.
     */
    public void apply(RunContext context)
    {
        this.states.forEach(state -> context.attach(state.create(context.entries)));
        context.register(this.stages);
        this.stages.getOrDefault(Stage.SORT, List.of()).forEach(rule -> rule.apply(context));
        context.group();
        this.stages.forEach((stage, rules) -> {
            if (stage != Stage.SORT)
                rules.forEach(rule -> rule.apply(context));
        });
    }
}
