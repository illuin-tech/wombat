package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;

import java.util.List;

/**
 * What the rules of the latest run flagged for one format.
 *
 * @param total how many flags
 * @param flags the page asked for, in the order the rules raised them
 */
public record FlagsResponse(long total, List<Flag> flags)
{
    /**
     * @param category what its flags are about, e.g. "Veto"
     * @param severity the highest of its flags'
     * @param count    how many flags it holds
     */
    public record Category(String category, Severity severity, long count) {}
}
