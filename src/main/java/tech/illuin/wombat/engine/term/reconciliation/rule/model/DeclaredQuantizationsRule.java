package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ModelState.Structural;
import tech.illuin.wombat.engine.term.reconciliation.tools.Quantizations;

import java.util.ArrayList;
import java.util.Optional;

/**
 * S7: a term declaring itself a quantization of a base-model, unless named as a model (S5) or not carrying its base's
 * name (S6): set aside, linked as a variant (L7).
 */
public final class DeclaredQuantizationsRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("S7", Stage.SORT, "Declared quantizations",
        "A term declaring itself a quantization of a base-model, unless named as a model (S5) or not carrying its base's name (S6): set aside, linked as a variant (L7).");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        context.pending = new ArrayList<>(context.pending.stream().filter(term -> {
            Optional<String> base = Quantizations.declaredBase(term);
            if (base.isEmpty() || state.named.contains(term.term()) || state.unlike.contains(term.term()))
                return true;
            state.structural.put(term.term(), new Structural(term, VariantRelation.QUANTIZED, base.get()));
            context.hit(INFO.id(), term.term(), base.get());
            return false;
        }).toList());
    }
}
