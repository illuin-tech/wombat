package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.engine.term.persistence.TermReconciliationEntity;
import tech.illuin.wombat.engine.term.reconciliation.run.FormatKpis;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * A reconciliation run, with high-level figures only.
 *
 * @param startedAt  when it started
 * @param finishedAt when it finished, null while it runs
 * @param durationMs how long it took, null while it runs
 * @param error      why it failed, null when it didn't
 * @param added      the links it added
 * @param moved      the links it moved to another wombat term
 * @param kept       the links it no longer places, kept as they were
 * @param retired    the wombat terms it retired
 * @param kpis       the figures of each format, empty for a failed run
 */
public record RunResponse(
    Instant startedAt,
    Instant finishedAt,
    Long durationMs,
    String error,
    long added,
    long moved,
    long kept,
    long retired,
    List<FormatKpis> kpis
) {
    public static RunResponse of(TermReconciliationEntity run, List<FormatKpis> kpis)
    {
        return new RunResponse(
            run.startedAt,
            run.finishedAt,
            run.finishedAt == null ? null : Duration.between(run.startedAt, run.finishedAt).toMillis(),
            run.error,
            orZero(run.added),
            orZero(run.moved),
            orZero(run.kept),
            orZero(run.retired),
            kpis
        );
    }

    private static long orZero(Long count)
    {
        return count == null ? 0 : count;
    }
}
