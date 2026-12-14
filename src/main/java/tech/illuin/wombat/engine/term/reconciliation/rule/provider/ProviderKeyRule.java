package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;

import java.util.HashMap;
import java.util.Map;

/**
 * P3: providers whose keys compare alike are one provider.
 */
public final class ProviderKeyRule implements TermRule
{
    private final ProviderKeys keys;

    private static final RuleInfo INFO = new RuleInfo("P3", "Normalised key",
        "Provider keys alike once lowercased, with _ and . as -, are one provider; loosely, separators and a trailing \"ai\" aside.");

    public ProviderKeyRule(ProviderKeys keys)
    {
        this.keys = keys;
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("loose", this.keys.loose());
    }

    @Override
    public void apply(RunContext context)
    {
        Map<String, Candidate> first = new HashMap<>();
        for (Candidate term : context.roots)
        {
            String key = this.keys.compared(term.key());
            Candidate other = first.putIfAbsent(key, term);
            if (other != null)
                context.union(other, term, INFO.id(), key);
        }
    }
}
