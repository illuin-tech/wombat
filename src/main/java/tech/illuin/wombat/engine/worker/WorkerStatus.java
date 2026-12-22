package tech.illuin.wombat.engine.worker;

import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.persistence.backend.api.store.SkippedMetrics;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What an aggregator knows of a worker, from its calls since the aggregator started, see {@link WorkerRegistry}.
 *
 * @param lastContactAt      the last call of the worker, accepted or not
 * @param info               what it last told of itself, {@code null} before it did: e.g. from a worker older than its aggregator
 * @param declaration        its last accepted declaration of environments, {@code null} before the first one
 * @param declarationError   why its last declaration was rejected, or that none got through lately though it calls,
 *                           {@code null} once one is accepted again
 * @param push               its last push of metrics, {@code null} before the first one: a worker only pushes when it sampled something
 * @param pushes             its pushes of the last {@link WorkerRegistry#HISTORY}, oldest first
 * @param healthHistory      its changes of health over the last {@link WorkerRegistry#HISTORY}, oldest first: the first
 *                           one may predate it, and holds until the next
 */
public record WorkerStatus(
    String id,
    WorkerHealth health,
    Instant lastContactAt,
    Info info,
    Declaration declaration,
    DeclarationError declarationError,
    Push push,
    List<PushSummary> pushes,
    List<HealthChange> healthHistory
)
{
    /**
     * A {@link WorkerInfo}, with whether each of its modules is active on the aggregator too: the metrics of a module
     * active on the worker only are skipped when pushed. Its {@code sampling} is {@code null} from a worker which does
     * not tell it, being older than its aggregator.
     */
    public record Info(
        Instant at,
        String version,
        String instance,
        Instant startedAt,
        String heartbeat,
        String environmentsFile,
        boolean environmentsApi,
        List<Module> modules,
        List<Sampling> sampling
    ) {}

    /**
     * @param active     on the worker
     * @param activeHere on the aggregator
     */
    public record Module(String type, boolean active, boolean activeHere) {}

    /**
     * A {@link WorkerInfo.Sampling}, with whether it is stalled: no new sample for {@link WorkerRegistry#stallAfter(long)}
     * when the worker told, e.g. as its source fails. The worker's logs tell why.
     */
    public record Sampling(String environment, String asset, String type, long every, Instant lastAt, Integer lastMetrics, boolean stalled) {}

    /** The environments the worker declares, and its assets by family, which the aggregator evaluates. */
    public record Declaration(Instant at, List<DeclaredEnvironment> environments, int assets, Map<ServiceFamily, Integer> families) {}

    /** @param workspace {@code null} for the default workspace */
    public record DeclaredEnvironment(String id, String workspace) {}

    public record DeclarationError(Instant at, String message) {}

    /**
     * A push, in series: each metric of an asset (e.g. the CPU of a container) the worker aggregated over its window.
     * A push with skipped series is unhealthy.
     */
    public record PushSummary(Instant at, int saved, int skipped) {}

    /** The worker turned to {@code health} at {@code since}. */
    public record HealthChange(Instant since, WorkerHealth health) {}

    /** The metrics of the push saved, and those skipped, by asset and reason. */
    public record Push(Instant at, int saved, int skipped, List<SkippedMetrics> errors) {}
}
