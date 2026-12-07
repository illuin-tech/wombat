package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;

import java.util.List;

/**
 * C4: flags an anchor with 8 same terms or more.
 */
public final class LargeGroupRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("C4", Stage.CHECK, "Large group", "Flags an anchor with 8 same terms or more.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        for (Anchor anchor : context.anchors)
        {
            long same = anchor.members.stream().filter(Link::same).count();
            if (same >= 8)
                context.flag(INFO.id(), "Large group", Severity.INFO, same + " same terms", List.of(), List.of(anchor.key));
        }
    }
}
