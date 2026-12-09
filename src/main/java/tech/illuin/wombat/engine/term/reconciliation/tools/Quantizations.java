package tech.illuin.wombat.engine.term.reconciliation.tools;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;

import java.util.Optional;

/**
 * What a term declares of the model it quantizes.
 */
public final class Quantizations
{
    private Quantizations() {}

    /**
     * @return the base-model a term declares itself a quantization of, empty when it declares none
     */
    public static Optional<String> declaredBase(Candidate term)
    {
        return Facts.text(term, "base-model-relation").filter("quantized"::equals).flatMap(relation -> Facts.term(term, "base-model"));
    }
}
