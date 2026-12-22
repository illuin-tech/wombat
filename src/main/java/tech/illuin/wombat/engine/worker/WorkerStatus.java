package tech.illuin.wombat.engine.worker;

import tech.illuin.wombat.core.asset.type.ServiceFamily;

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
 * @param lastPushAt         its last push of metrics to get through, {@code null} before the first one: a worker only pushes when
 *                           it sampled something
 * @param pushes             the windows it pushed over the last {@link WorkerRegistry#HISTORY}, oldest first
 * @param pushedAssets       what it pushed for each asset over the last {@link WorkerRegistry#HISTORY}, by environment and asset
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
    Instant lastPushAt,
    List<PushedWindow> pushes,
    List<PushedAsset> pushedAssets,
    List<HealthChange> healthHistory
)
{
    /**
     * A {@link WorkerInfo}, with whether its version differs from the aggregator's, and whether each of its modules is
     * active on the aggregator too: the metrics of a module active on the worker only are skipped when pushed. Its
     * {@code sampling} is {@code null} from a worker which does not tell it, being older than its aggregator.
     */
    public record Info(
        Instant at,
        String version,
        boolean versionDiffers,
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
     * A window of the worker, in series: each metric of an asset (e.g. the CPU of a container) it aggregated over it. The
     * worker pushes it in one call per service family, summed here.
     *
     * @param window its start, on the worker's clock
     * @param at     when it was last pushed
     * @param lost   those skipped, e.g. without an active module, or which the aggregator failed to save
     */
    public record PushedWindow(Instant window, Instant at, int saved, int lost) {}

    /**
     * The series pushed for an asset, as in {@link PushedWindow}.
     *
     * @param asset       as the worker knows it
     * @param lastSavedAt {@code null} when none was saved
     * @param lastLostAt  {@code null} when none was lost
     * @param reason      why the last ones lost were
     */
    public record PushedAsset(String environment, String asset, String type, int saved, int lost, Instant lastSavedAt, Instant lastLostAt, String reason) {}

    /** The worker turned to {@code health} at {@code since}. */
    public record HealthChange(Instant since, WorkerHealth health) {}
}
