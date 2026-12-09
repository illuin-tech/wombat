package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;

import java.util.List;
import java.util.Map;

/**
 * P6: a hosting product links to its provider's anchor as a variant ({@code product}); one whose provider has no
 * anchor stays unlinked.
 */
public final class ProductVariantsRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("P6", "Products as variants",
        "A hosting product links to its provider's anchor as a variant (product).");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ProviderState providers = context.state(ProviderState.class);
        for (Map.Entry<Candidate, String> product : providers.products)
            context.anchors.stream()
                .filter(anchor -> anchor.key.equals(product.getValue()))
                .findFirst()
                .ifPresentOrElse(
                    anchor -> anchor.members.add(context.link(INFO.id(), product.getKey().term(), Kind.VARIANT, "product of " + product.getValue(), VariantRelation.PRODUCT)),
                    () -> context.unlink(INFO.id(), RunContext.UNLINKED_VARIANT, "product of " + product.getValue() + ", which matches no wombat term", List.of(product.getKey().term()))
                );
    }
}
