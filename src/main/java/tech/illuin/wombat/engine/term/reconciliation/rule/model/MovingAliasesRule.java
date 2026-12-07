package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;

import java.util.ArrayList;

/**
 * S2: a key ending as a moving alias ({@code -latest}) names whichever snapshot is current: set aside, linked last (L6).
 */
public final class MovingAliasesRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("S2", Stage.SORT, "Moving aliases",
        "A key ending as a moving alias (-latest) is set aside, linked last (L6).");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        context.pending = new ArrayList<>(context.pending.stream().filter(term -> {
            if (!state.key(term).moving())
                return true;
            state.movers.add(term);
            context.hit(INFO.id(), term.term(), "");
            return false;
        }).toList());
    }
}
