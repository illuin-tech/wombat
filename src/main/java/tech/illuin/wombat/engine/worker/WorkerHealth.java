package tech.illuin.wombat.engine.worker;

/** How a worker fares, from its last calls, see {@link WorkerRegistry}: the first that applies. */
public enum WorkerHealth
{
    /** No call for {@link WorkerRegistry#SILENT_AFTER}: the worker is likely down, or cannot reach the aggregator. */
    SILENT,
    /** No call for {@link WorkerRegistry#LATE_AFTER}, though it declares its environments every minute. */
    LATE,
    /**
     * Its last declaration was rejected or none got through lately, the aggregator still evaluating the assets of the last
     * accepted one, or it failed to sample one of its assets for long: see {@link WorkerStatus.Sampling#stalled()}.
     */
    FAILING,
    HEALTHY,
    ;
}
