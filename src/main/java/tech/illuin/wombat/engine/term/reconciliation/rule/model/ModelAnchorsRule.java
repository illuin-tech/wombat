package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;

import java.util.List;
import java.util.Map;

/**
 * A1: a group of models several vocabularies list gets a wombat term, keyed by its most common written key (dots kept,
 * C20). A group made of copies only waits for its model (L5).
 */
public final class ModelAnchorsRule implements TermRule
{
    private final int minVocabularies;

    private static final RuleInfo INFO = new RuleInfo("A1", "Anchors",
        "A group of models spanning the minimum vocabularies or more gets a wombat term, keyed by its most common written key and "
            + "named after the first vocabulary naming it. A group made only of copies waits for its model (L5).");

    /**
     * @param minVocabularies how many vocabularies a group spans at least
     */
    public ModelAnchorsRule(int minVocabularies)
    {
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
        ModelState state = context.state(ModelState.class);
        for (List<Candidate> group : context.rootGroups())
        {
            if (group.stream().allMatch(term -> state.copy(term).isPresent()))
            {
                state.copyGroups.add(group);
                continue;
            }
            if (RunContext.vocabularies(group) < this.minVocabularies)
            {
                context.unlinkGroup(INFO.id(), group);
                continue;
            }
            Anchor anchor = new Anchor(RunContext.mostCommon(group.stream().map(term -> state.key(term).shown()).toList()), context.name(group), null);
            context.hit(INFO.id(), anchor, group.size() + " terms");
            context.groupOf.put(anchor, group);
            context.anchors.add(anchor);
        }
    }
}
