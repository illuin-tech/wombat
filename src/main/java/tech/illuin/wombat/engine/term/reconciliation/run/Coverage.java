package tech.illuin.wombat.engine.term.reconciliation.run;

/**
 * How the listed terms of one vocabulary resolve: as the same as a wombat term, as one of its snapshots, as another
 * variant (resolution approximates them), or not at all.
 *
 * @param vocabulary the vocabulary's prefix
 * @param terms      its listed terms
 * @param same       those the same as a wombat term
 * @param snapshot   those a snapshot of one
 * @param variant    those another variant of one: a tier, an offering, a copy, a product
 * @param unlinked   those no wombat term holds
 */
public record Coverage(
    String vocabulary,
    long terms,
    long same,
    long snapshot,
    long variant,
    long unlinked
) {
    /** Which of a vocabulary's terms a figure counts */
    public enum Category
    {
        SAME,
        SNAPSHOT,
        VARIANT,
        UNLINKED,
    }
}
