package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.VariantRelation;

import java.util.List;

/**
 * What names the same model or thing as a term, as the API serves it.
 *
 * @param term        the term asked about, or the one its key matched when no catalog lists it
 * @param head        its wombat term, as written; null when it links to none
 * @param equivalents the term itself first, then what names the same thing, then its variants one link away
 */
public record EquivalentsResponse(
    TermEntryResponse term,
    String head,
    List<Equivalent> equivalents
) {
    /**
     * @param entry    the equivalent term
     * @param match    {@code EXACT} for the term itself, {@code TRANSLATED} for the same thing, {@code APPROXIMATED} for a
     *                 variant of it or the model of a variant
     * @param relation for an approximation, the relation crossed, e.g. {@code snapshot}, {@code offering}; null otherwise
     */
    public record Equivalent(
        TermEntryResponse entry,
        String match,
        VariantRelation relation
    ) {}
}
