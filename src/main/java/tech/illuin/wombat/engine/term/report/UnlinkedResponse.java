package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.engine.term.reconciliation.result.Unlinked;

import java.util.List;

/**
 * The terms the latest run left unlinked for one reason.
 *
 * @param reason why, e.g. {@code single-vocabulary group}, {@code excluded}
 * @param total  how many terms
 * @param terms  the page asked for, each with its group
 */
public record UnlinkedResponse(String reason, long total, List<Unlinked> terms)
{
    /**
     * @param reason why terms are unlinked
     * @param count  how many are
     */
    public record Reason(String reason, long count) {}
}
