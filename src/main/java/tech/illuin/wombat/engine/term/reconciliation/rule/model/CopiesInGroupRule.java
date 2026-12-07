package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;

import java.util.List;
import java.util.Optional;

/**
 * L1: a quantized or repackaged copy grouped with its model links to it as a variant; the group's other terms are its
 * models, for the next link rules.
 */
public final class CopiesInGroupRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("L1", Stage.LINK, "Copies in a group",
        "A quantized or repackaged copy grouped with its model links to it as a variant.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        for (Anchor anchor : context.anchors)
        {
            List<Candidate> group = context.groupOf.get(anchor);
            for (Candidate term : group)
            {
                Optional<VariantRelation> copy = state.copy(term);
                copy.ifPresent(relation -> anchor.members.add(context.link(INFO.id(), term.term(), Kind.VARIANT, "", relation)));
            }
            state.modelsOf.put(anchor, group.stream().filter(term -> state.copy(term).isEmpty()).toList());
        }
    }
}
