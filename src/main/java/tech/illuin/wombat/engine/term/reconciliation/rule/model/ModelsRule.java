package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;

import java.util.ArrayList;
import java.util.List;

/**
 * S8: the terms no sort rule set aside are models, which the group rules join.
 */
public final class ModelsRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("S8", Stage.SORT, "Models", "The terms left are models, for the group rules.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        context.roots = new ArrayList<>(context.pending);
        for (Candidate term : context.roots)
        {
            context.members.put(term.term(), new ArrayList<>(List.of(term)));
            context.hit(INFO.id(), term.term(), "");
        }
    }
}
