package tech.illuin.wombat.engine.term.reconciliation;

import java.util.List;
import java.util.Objects;

/**
 * The rules of one term format, run in order over one context: a composite of {@link TermRule}s, with the states they
 * share beyond what every format's rules do, e.g. how model keys read.
 */
public final class RulePipeline
{
    private final List<TermRule> rules;
    private final List<PipelineState.Factory> states;

    /**
     * @param rules  in the order they run
     * @param states what makes each state the rules share, at the start of each run
     */
    public RulePipeline(List<TermRule> rules, List<PipelineState.Factory> states)
    {
        Objects.requireNonNull(rules, "rules cannot be null");
        this.rules = List.copyOf(rules);
        this.states = List.copyOf(states);
        if (rules.stream().map(rule -> rule.info().id()).distinct().count() != rules.size())
            throw new IllegalArgumentException("rule ids must be unique in a pipeline");
    }

    public List<TermRule> rules()
    {
        return this.rules;
    }

    /**
     * Runs each rule in turn over {@code context}, which keeps what each applied to.
     */
    public void apply(RunContext context)
    {
        this.states.forEach(state -> context.attach(state.create(context.entries)));
        context.register(this.rules);
        for (TermRule rule : this.rules)
            rule.apply(context);
    }
}
