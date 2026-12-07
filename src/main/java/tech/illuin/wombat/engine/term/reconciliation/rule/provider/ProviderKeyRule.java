package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext.Reason;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * P3: providers whose keys compare alike are one provider.
 */
public final class ProviderKeyRule implements TermRule
{
    private final ProviderKeys keys;

    private static final RuleInfo INFO = new RuleInfo("P3", Stage.GROUP, "Normalised key",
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
        Map<String, String> first = new HashMap<>();
        for (Candidate term : context.roots)
        {
            String key = this.keys.compared(term.key());
            context.groups.find(term.term());
            String other = first.putIfAbsent(key, term.term());
            if (other == null)
                continue;
            context.groups.union(other, term.term());
            for (String joined : List.of(other, term.term()))
            {
                if (context.reasons.containsKey(joined))
                    continue;
                context.reasons.put(joined, new Reason(INFO.id(), key));
                context.hit(INFO.id(), joined, key);
            }
        }
    }
}
