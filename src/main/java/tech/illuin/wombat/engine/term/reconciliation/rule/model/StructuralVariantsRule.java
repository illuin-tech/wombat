package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext.Placement;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ModelState.Structural;

import java.util.Map;
import java.util.Optional;

/**
 * L7: a tier, an offering or a declared quantization links as a variant to the anchor holding its base-model, a
 * snapshot's included; a base with no anchor leaves it unlinked.
 */
public final class StructuralVariantsRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("L7", Stage.LINK, "Structural variants",
        "A tier, an offering or a declared quantization links as a variant to the anchor holding its base-model, a snapshot's included; a base with no anchor leaves it unlinked.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        Map<String, Placement> placements = context.placements();
        for (Structural variant : state.structural.values())
        {
            Optional<Placement> placement = state.rootOf(variant.base()).map(base -> placements.get(base.term()));
            if (placement.isPresent())
                placement.get().anchor().members.add(context.link(INFO.id(), variant.term().term(), Kind.VARIANT, "base-model " + variant.base(), variant.relation()));
            else
                context.unlink("variant of an unheaded model", INFO.id(), variant.term().term(), "base-model " + variant.base() + " matches no wombat term");
        }
    }
}
