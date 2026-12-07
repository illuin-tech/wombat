package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext.Reason;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * P4: providers with the same name, letters and digits only ("Mistral AI"), are one provider.
 */
public final class ProviderNameRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("P4", Stage.GROUP, "Same name",
        "Providers with the same name, letters and digits only (\"Mistral AI\"), are one provider.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        Map<String, String> byName = new HashMap<>();
        for (Candidate term : context.roots)
        {
            if (term.name() == null)
                continue;
            String name = term.name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            String other = byName.get(name);
            if (other == null || context.groups.find(other).equals(context.groups.find(term.term())))
            {
                byName.put(name, term.term());
                continue;
            }
            context.groups.union(other, term.term());
            String why = "same name as " + other;
            context.reasons.put(term.term(), new Reason(INFO.id(), why));
            context.hit(INFO.id(), term.term(), why);
        }
    }
}
