package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ModelState.Structural;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;

/**
 * S3, S4: a term declaring a {@code base-model-relation} of {@code relation} is a variant of its base-model, e.g. a tier
 * (OpenRouter's {@code :free}) or an offering (a provider serving it): set aside, linked as a variant (L7).
 */
public final class StructuralRule implements TermRule
{
    private final RuleInfo info;
    private final VariantRelation relation;

    /**
     * @param info     the rule, one per relation
     * @param relation the relation, e.g. {@code tier}
     */
    public StructuralRule(RuleInfo info, VariantRelation relation)
    {
        this.info = info;
        this.relation = relation;
    }

    public static StructuralRule tiers()
    {
        return new StructuralRule(new RuleInfo("S3", Stage.SORT, "Tiers",
            "A term declaring base-model-relation tier (OpenRouter's :free, :batch) is a pricing condition of its base-model: set aside, linked as a variant (L7)."), VariantRelation.TIER);
    }

    public static StructuralRule offerings()
    {
        return new StructuralRule(new RuleInfo("S4", Stage.SORT, "Offerings",
            "A term declaring base-model-relation offering is its provider-id serving its base-model: set aside, linked as a variant (L7)."), VariantRelation.OFFERING);
    }

    @Override
    public RuleInfo info()
    {
        return this.info;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("relation", this.relation.key());
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        context.pending = new ArrayList<>(context.pending.stream().filter(term -> {
            Optional<String> base = Facts.term(term, "base-model");
            if (base.isEmpty() || Facts.text(term, "base-model-relation").filter(this.relation.key()::equals).isEmpty())
                return true;
            state.structural.put(term.term(), new Structural(term, this.relation, base.get()));
            context.hit(this.info.id(), term.term(), this.why(term));
            return false;
        }).toList());
    }

    /* a tier by its name, an offering by its provider */
    private String why(Candidate term)
    {
        int colon = term.key().indexOf(':');
        return switch (this.relation)
        {
            case TIER -> colon < 0 ? "tier" : term.key().substring(colon + 1);
            case OFFERING -> Facts.term(term, "provider-id").orElse("offering");
            default -> this.relation.key();
        };
    }
}
