package tech.illuin.wombat.engine.term.reconciliation.evidence;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;

/**
 * Something two terms agree on, which makes a weak match trustworthy (R2b).
 */
public interface Corroboration
{
    /** What agrees, as flags name it, e.g. {@code release-date} */
    String key();

    boolean agrees(Candidate a, Candidate b);
}
