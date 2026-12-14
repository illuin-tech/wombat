package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;

import java.util.ArrayList;
import java.util.List;

/**
 * S1: a router or a moving entry names whichever model it routes to today: never linked (Encyclopaedia D4).
 */
public final class ExcludedRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("S1", "Routers and moving entries",
        "A term whose metadata says moving or router names whichever model it routes to: never linked.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        context.roots = new ArrayList<>(context.roots.stream().filter(term -> {
            boolean router = Facts.flag(term, "router").orElse(false);
            if (!router && !Facts.flag(term, "moving").orElse(false))
                return true;
            context.unlink(INFO.id(), "Router or moving entry", router ? "router" : "moving", List.of(term.term()));
            context.hit(INFO.id(), term.term(), router ? "router" : "moving");
            return false;
        }).toList());
    }
}
