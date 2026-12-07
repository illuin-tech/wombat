package tech.illuin.wombat.engine.term.reconciliation;

/**
 * The stages of a pipeline, in the order its rules run: each rule belongs to one.
 */
public enum Stage
{
    /** What each term is, before grouping */
    SORT,
    /** What keeps terms apart */
    GUARD,
    /** Which terms are one model */
    GROUP,
    /** Which groups get a wombat term */
    ANCHOR,
    /** How each term links to its anchor */
    LINK,
    /** What looks off */
    CHECK,
}
