package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

/**
 * R2a: terms with the same normalised key and the same date join first, so that a dated term joins its twins before an
 * older model of its name.
 */
public final class SameKeyAndDateRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("R2a", Stage.GROUP, "Same key and date",
        "Terms with the same normalised key and the same date join first, so a dated term joins its twins before an older model of its name.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        for (List<Candidate> twins : context.roots.stream()
            .collect(Collectors.groupingBy(term -> state.key(term).norm() + "|" + (state.key(term).date() == null ? "" : state.key(term).date().raw()), LinkedHashMap::new, Collectors.toList()))
            .values())
            for (Candidate twin : twins.subList(1, twins.size()))
                context.union(twins.getFirst(), twin, INFO.id(), "");
    }
}
