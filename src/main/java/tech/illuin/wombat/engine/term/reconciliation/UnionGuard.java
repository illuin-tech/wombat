package tech.illuin.wombat.engine.term.reconciliation;

import java.util.List;

/**
 * What keeps two groups apart: every union of the run asks the guards the guard-stage rules registered, in order, and
 * the first refusing keeps the groups apart.
 */
@FunctionalInterface
public interface UnionGuard
{
    /**
     * @param a     the terms of one group
     * @param b     the terms of the other
     * @param label the rule asking, with its reason, for the flags
     */
    Verdict check(List<Candidate> a, List<Candidate> b, String label);

    /**
     * @param refused whether the groups stay apart
     * @param note    what to flag once they are joined, null when nothing
     */
    record Verdict(boolean refused, Runnable note)
    {
        public static final Verdict ALLOW = new Verdict(false, null);
        public static final Verdict REFUSE = new Verdict(true, null);

        public static Verdict allow(Runnable note)
        {
            return new Verdict(false, note);
        }
    }
}
