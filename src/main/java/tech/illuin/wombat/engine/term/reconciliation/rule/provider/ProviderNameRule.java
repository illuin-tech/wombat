package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * P4: providers with the same name, letters and digits only ("Mistral AI"), are one provider.
 */
public final class ProviderNameRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("P4", "Same name",
        "Providers with the same name, letters and digits only (\"Mistral AI\"), are one provider.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        Map<String, Candidate> byName = new HashMap<>();
        for (Candidate term : context.roots)
        {
            if (term.name() == null)
                continue;
            String name = term.name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            Candidate other = byName.get(name);
            if (other == null || context.groups.find(other.term()).equals(context.groups.find(term.term())))
                byName.put(name, term);
            else
                context.union(other, term, INFO.id(), "same name: " + term.name());
        }
    }
}
