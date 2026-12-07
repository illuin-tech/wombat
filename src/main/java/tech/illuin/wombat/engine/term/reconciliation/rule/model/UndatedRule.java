package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;

/**
 * L4: an undated model of a group is the same as its anchor.
 */
public final class UndatedRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("L4", Stage.LINK, "Undated terms are the model", "An undated term of the group is the same as the model.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        for (Anchor anchor : context.anchors)
        {
            if (context.placed.contains(anchor))
                continue;
            for (Candidate term : state.modelsOf.get(anchor))
                if (state.key(term).date() == null)
                    anchor.members.add(context.link(INFO.id(), term.term(), Kind.SAME, "", null));
        }
    }
}
