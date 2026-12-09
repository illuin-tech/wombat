package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;

import java.util.List;
import java.util.Map;

/**
 * P5: a group of providers several vocabularies list gets a wombat term, keyed by its most common key.
 */
public final class ProviderAnchorsRule implements TermRule
{
    private final ProviderKeys keys;
    private final int minVocabularies;

    private static final RuleInfo INFO = new RuleInfo("P5", "Anchors",
        "A group spanning the minimum vocabularies or more gets a wombat term, keyed by its most common key.");

    /**
     * @param keys            how provider keys read
     * @param minVocabularies how many vocabularies a group spans at least
     */
    public ProviderAnchorsRule(ProviderKeys keys, int minVocabularies)
    {
        this.keys = keys;
        this.minVocabularies = minVocabularies;
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("min-vocabularies", this.minVocabularies);
    }

    @Override
    public void apply(RunContext context)
    {
        for (List<Candidate> group : context.rootGroups())
        {
            if (RunContext.vocabularies(group) < this.minVocabularies)
            {
                context.unlinkGroup(INFO.id(), group);
                continue;
            }
            Anchor anchor = new Anchor(RunContext.mostCommon(group.stream().map(term -> this.keys.of(term.key())).toList()), context.name(group), null);
            context.hit(INFO.id(), anchor.key, group.size() + " terms");
            for (Candidate term : group)
                anchor.members.add(context.link(INFO.id(), term.term(), Kind.SAME, "", null));
            context.anchors.add(anchor);
        }
    }
}
