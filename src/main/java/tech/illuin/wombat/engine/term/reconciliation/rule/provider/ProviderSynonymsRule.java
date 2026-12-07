package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext.Reason;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;

import java.util.Map;

/**
 * P2: a provider key read as another through an explicit synonym ({@code qwen} as {@code alibaba}): it records why,
 * and P3 groups by the key it reads as.
 */
public final class ProviderSynonymsRule implements TermRule
{
    private final ProviderKeys keys;

    private static final RuleInfo INFO = new RuleInfo("P2", Stage.GROUP, "Synonyms",
        "Synonyms read a provider key as another, the same organisation (qwen as alibaba).");

    public ProviderSynonymsRule(ProviderKeys keys)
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
        return Map.of("synonyms", this.keys.synonyms());
    }

    @Override
    public void apply(RunContext context)
    {
        for (Candidate term : context.roots)
        {
            String normalised = ProviderKeys.normalised(term.key());
            String read = this.keys.of(term.key());
            if (read.equals(normalised))
                continue;
            String why = normalised + " → " + read;
            context.reasons.put(term.term(), new Reason(INFO.id(), why));
            context.hit(INFO.id(), term.term(), why);
        }
    }
}
