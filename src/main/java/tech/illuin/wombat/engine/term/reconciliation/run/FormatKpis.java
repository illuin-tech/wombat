package tech.illuin.wombat.engine.term.reconciliation.run;

import java.util.List;

/**
 * What a run made of one format, in figures, as the history of runs shows them.
 *
 * @param format         the term format
 * @param terms          the terms it read
 * @param anchors        the top anchors it minted
 * @param variantAnchors the variant anchors under them
 * @param unlinked       the listed terms no wombat term holds
 * @param warnings       the flags of severity {@code WARN}
 * @param listed         the terms listed, unlisted ones aside
 * @param matched        those matching a wombat term, as the same thing or a variant
 * @param coverage       how each vocabulary's listed terms are linked after the run
 */
public record FormatKpis(
    String format,
    long terms,
    long anchors,
    long variantAnchors,
    long unlinked,
    long warnings,
    long listed,
    long matched,
    List<Coverage> coverage
) {
    public FormatKpis
    {
        coverage = List.copyOf(coverage);
    }

    /**
     * @return the figures, with how many terms are listed, unlinked and match a wombat term summed over the vocabularies,
     *         as coverage counts them
     */
    public static FormatKpis of(String format, long terms, long anchors, long variantAnchors, long warnings, List<Coverage> coverage)
    {
        return new FormatKpis(
            format,
            terms,
            anchors,
            variantAnchors,
            coverage.stream().mapToLong(Coverage::unlinked).sum(),
            warnings,
            coverage.stream().mapToLong(Coverage::terms).sum(),
            coverage.stream().mapToLong(vocabulary -> vocabulary.terms() - vocabulary.unlinked()).sum(),
            coverage
        );
    }
}
