package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;

import java.util.ArrayList;

/**
 * S1: a router or a moving entry names whichever model it routes to today: never linked (Encyclopaedia D4).
 */
public final class ExcludedRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("S1", Stage.SORT, "Routers and moving entries",
        "A term whose metadata says moving or router names whichever model it routes to: never linked.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        context.pending = new ArrayList<>(context.pending.stream().filter(term -> {
            boolean router = Facts.flag(term, "router").orElse(false);
            if (!router && !Facts.flag(term, "moving").orElse(false))
                return true;
            context.unlink("excluded", INFO.id(), term.term(), router ? "router" : "moving");
            context.hit(INFO.id(), term.term(), router ? "router" : "moving");
            return false;
        }).toList());
    }
}
