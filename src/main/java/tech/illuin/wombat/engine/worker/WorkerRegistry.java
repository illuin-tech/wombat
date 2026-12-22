package tech.illuin.wombat.engine.worker;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.ServiceFamily;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The workers which called this aggregator, with what they told of themselves and their last declaration and push, see
 * {@code WorkerController} and {@code MetricController}. Held in memory: it starts empty, every worker shows up again at
 * its next declaration (every minute) and its push stats at its next push. Each replica only knows the calls it served.
 * Each worker also gets the {@code wombat.worker.declaration.age} and {@code wombat.worker.push.age} gauges, in seconds,
 * tagged with its {@code worker} id, to alert on. Its pushes and changes of health over the last {@link #HISTORY} are kept
 * too: the health is checked every minute, to catch a worker turning late or silent. A worker silent for
 * {@link #FORGET_AFTER} is forgotten, with its gauges: e.g. one renamed or removed.
 */
@ApplicationScoped
public class WorkerRegistry
{
    /** Three missed declarations. */
    public static final Duration LATE_AFTER = Duration.ofMinutes(3);
    public static final Duration SILENT_AFTER = Duration.ofMinutes(15);
    public static final Duration FORGET_AFTER = Duration.ofDays(7);
    /** How far back the pushes and changes of health of a worker are kept. */
    public static final Duration HISTORY = Duration.ofHours(6);
    /** The least time an asset may go without a new sample before it is stalled, whatever its sampling interval. */
    public static final Duration MIN_STALL = Duration.ofMinutes(2);

    private static final String TAG_WORKER = "worker";
    private static final String DECLARATION_AGE = "wombat.worker.declaration.age";
    private static final String PUSH_AGE = "wombat.worker.push.age";
    private static final String NO_DECLARATION = "None got through for over " + LATE_AFTER.toMinutes() + " minutes, though the worker calls: its logs tell why";

    private final Map<String, State> workers = new ConcurrentHashMap<>();
    private final Map<String, History> histories = new ConcurrentHashMap<>();
    private final Set<String> gauged = ConcurrentHashMap.newKeySet();
    private final MeterRegistry meters;
    private final Clock clock;
    private final String version;

    @Inject
    public WorkerRegistry(MeterRegistry meters, @ConfigProperty(name = "quarkus.application.version", defaultValue = "unknown") String version)
    {
        this(meters, version, Clock.systemUTC());
    }

    public WorkerRegistry(MeterRegistry meters, String version, Clock clock)
    {
        this.meters = meters;
        this.version = version;
        this.clock = clock;
    }

    /** It told what it runs and how it is configured. */
    public void reported(String worker, WorkerInfo info)
    {
        Instant now = this.clock.instant();
        this.update(worker, state -> new State(state.id(), state.firstContactAt(), Reported.after(state.info(), now, info), state.declaration(), state.declarationError(), state.pushedAt()));
    }

    /** Its declaration was accepted. */
    public void declared(String worker, List<WorkerStatus.DeclaredEnvironment> environments, int assets, Map<ServiceFamily, Integer> families)
    {
        WorkerStatus.Declaration declaration = new WorkerStatus.Declaration(this.clock.instant(), List.copyOf(environments), assets, Map.copyOf(families));
        this.update(worker, state -> new State(state.id(), state.firstContactAt(), state.info(), declaration, null, state.pushedAt()));
    }

    /** Its declaration was rejected, so the aggregator keeps the assets of the last accepted one. */
    public void declarationFailed(String worker, String message)
    {
        WorkerStatus.DeclarationError error = new WorkerStatus.DeclarationError(this.clock.instant(), message);
        this.update(worker, state -> new State(state.id(), state.firstContactAt(), state.info(), state.declaration(), error, state.pushedAt()));
    }

    /** Its push got through, though some of its metrics may be lost. */
    public void pushed(String worker, List<PushedMetric> metrics)
    {
        Instant now = this.clock.instant();
        this.update(worker, state -> new State(state.id(), state.firstContactAt(), state.info(), state.declaration(), state.declarationError(), now));
        this.history(worker).pushed(metrics, now, this.horizon());
    }

    /** Its push was not saved: all its metrics are lost, and the age of its last push keeps growing. */
    public void pushFailed(String worker, List<PushedMetric> metrics)
    {
        this.histories.computeIfPresent(worker, (id, history) -> {
            history.pushed(metrics, this.clock.instant(), this.horizon());
            return history;
        });
    }

    /** Records the workers turning late or silent, which no call tells, and forgets those silent for long. */
    @Scheduled(identity = "wombat-worker-health", every = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public void checkHealth()
    {
        this.workers.keySet().forEach(worker -> this.workers.computeIfPresent(worker, (id, state) -> {
            if (Duration.between(state.lastContactAt(), this.clock.instant()).compareTo(FORGET_AFTER) <= 0)
                return this.recordHealth(state);
            this.forget(id);
            return null;
        }));
    }

    /**
     * @param activeHere whether a module, by type name, is active on this aggregator
     * @return the workers by id
     */
    public List<WorkerStatus> list(Predicate<String> activeHere)
    {
        Instant now = this.clock.instant();
        return this.workers.values().stream()
            .sorted(Comparator.comparing(State::id))
            .map(state -> state.status(now, this.version, activeHere, this.history(state.id()), this.horizon()))
            .toList();
    }

    private void update(String worker, UnaryOperator<State> change)
    {
        this.workers.compute(worker, (id, state) -> this.recordHealth(
            change.apply(state == null ? new State(id, this.clock.instant(), null, null, null, null) : state)
        ));
        if (this.gauged.add(worker))
            this.gauge(worker);
    }

    /** Called while the worker's entry is locked, so that concurrent calls record its health in order. */
    private State recordHealth(State state)
    {
        Instant now = this.clock.instant();
        this.history(state.id()).health(now, state.health(now), this.horizon());
        return state;
    }

    private void forget(String worker)
    {
        this.histories.remove(worker);
        this.gauged.remove(worker);
        for (String gauge : List.of(DECLARATION_AGE, PUSH_AGE))
            this.meters.find(gauge).tag(TAG_WORKER, worker).meters().forEach(this.meters::remove);
    }

    private History history(String worker)
    {
        return this.histories.computeIfAbsent(worker, id -> new History());
    }

    private Instant horizon()
    {
        return this.clock.instant().minus(HISTORY);
    }

    private void gauge(String worker)
    {
        Gauge.builder(DECLARATION_AGE, this, registry -> registry.age(worker, State::declaredAt))
            .description("Seconds since the worker's last accepted declaration of environments, NaN before the first one")
            .baseUnit("seconds")
            .tag(TAG_WORKER, worker)
            .register(this.meters);
        Gauge.builder(PUSH_AGE, this, registry -> registry.age(worker, State::pushedAt))
            .description("Seconds since the worker's last push of metrics, NaN before the first one")
            .baseUnit("seconds")
            .tag(TAG_WORKER, worker)
            .register(this.meters);
    }

    private double age(String worker, Function<State, Instant> at)
    {
        State state = this.workers.get(worker);
        Instant instant = state == null ? null : at.apply(state);
        return instant == null ? Double.NaN : Duration.between(instant, this.clock.instant()).toMillis() / 1000.0;
    }

    /**
     * How long an asset sampled every {@code every} seconds may go without a new sample before it is stalled: three missed ones,
     * and no less than {@link #MIN_STALL}, which leaves a slow source the time to time out.
     */
    public static Duration stallAfter(long every)
    {
        Duration missed = Duration.ofSeconds(every).multipliedBy(3);
        return missed.compareTo(MIN_STALL) > 0 ? missed : MIN_STALL;
    }

    /**
     * A metric a worker pushed.
     *
     * @param window the start of the window it covers
     * @param loss   why it was not saved, {@code null} when it was
     */
    public record PushedMetric(AssetIdentity asset, Instant window, String loss) {}

    /** The last sample told for an asset, {@code null} before the first one, and since when it is the last. */
    private record LastSample(Instant at, Instant toldSince) {}

    /**
     * An asset is stalled when the worker keeps telling the same last sample. Timed by this aggregator's clock alone, as
     * the worker's may be off, and from when it first tells the asset, which leaves a new one the time to be sampled.
     *
     * @param samples by environment and asset
     */
    private record Reported(Instant at, WorkerInfo info, Map<List<String>, LastSample> samples)
    {
        static Reported after(Reported previous, Instant now, WorkerInfo info)
        {
            Map<List<String>, LastSample> samples = new HashMap<>();
            for (WorkerInfo.Sampling asset : info.sampling() == null ? List.<WorkerInfo.Sampling>of() : info.sampling())
            {
                LastSample last = previous == null ? null : previous.samples.get(key(asset));
                samples.put(key(asset), last != null && Objects.equals(last.at(), asset.lastAt()) ? last : new LastSample(asset.lastAt(), now));
            }
            return new Reported(now, info, samples);
        }

        private static List<String> key(WorkerInfo.Sampling asset)
        {
            return List.of(asset.environment(), asset.asset());
        }

        WorkerStatus.Info status(String version, Predicate<String> activeHere)
        {
            List<WorkerStatus.Module> modules = this.info.modules().stream()
                .map(module -> new WorkerStatus.Module(module.type(), module.active(), activeHere.test(module.type())))
                .toList();
            return new WorkerStatus.Info(
                this.at, this.info.version(), !this.info.version().equals(version), this.info.instance(), this.info.startedAt(), this.info.heartbeat(),
                this.info.environmentsFile(), this.info.environmentsApi(), modules, this.sampling()
            );
        }

        /** Judged when the worker told, so that a silent worker does not stall all its assets on top. */
        private List<WorkerStatus.Sampling> sampling()
        {
            if (this.info.sampling() == null)
                return null;
            return this.info.sampling().stream()
                .map(asset -> {
                    boolean stalled = Duration.between(this.samples.get(key(asset)).toldSince(), this.at).compareTo(stallAfter(asset.every())) > 0;
                    return new WorkerStatus.Sampling(asset.environment(), asset.asset(), asset.type(), asset.every(), asset.lastAt(), asset.lastMetrics(), stalled);
                })
                .toList();
        }

        boolean stalled()
        {
            return this.info.sampling() != null && this.sampling().stream().anyMatch(WorkerStatus.Sampling::stalled);
        }
    }

    private record State(String id, Instant firstContactAt, Reported info, WorkerStatus.Declaration declaration, WorkerStatus.DeclarationError declarationError, Instant pushedAt)
    {
        Instant declaredAt()
        {
            return this.declaration == null ? null : this.declaration.at();
        }

        Instant lastContactAt()
        {
            return Stream.of(this.info == null ? null : this.info.at(), this.declaredAt(), this.declarationError == null ? null : this.declarationError.at(), this.pushedAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        }

        /**
         * Why its last declaration was rejected, or else that none got through lately though it calls: e.g. one this
         * aggregator cannot read, or fails to save, is refused without being recorded.
         */
        WorkerStatus.DeclarationError failure()
        {
            if (this.declarationError != null)
                return this.declarationError;
            Instant due = (this.declaration == null ? this.firstContactAt : this.declaration.at()).plus(LATE_AFTER);
            return this.lastContactAt().isAfter(due) ? new WorkerStatus.DeclarationError(due, NO_DECLARATION) : null;
        }

        WorkerStatus status(Instant now, String version, Predicate<String> activeHere, History history, Instant horizon)
        {
            return new WorkerStatus(
                this.id, this.health(now), this.lastContactAt(),
                this.info == null ? null : this.info.status(version, activeHere), this.declaration, this.failure(), this.pushedAt,
                history.windows(horizon), history.assets(horizon), history.healthChanges()
            );
        }

        WorkerHealth health(Instant now)
        {
            Duration silence = Duration.between(this.lastContactAt(), now);
            if (silence.compareTo(SILENT_AFTER) > 0)
                return WorkerHealth.SILENT;
            if (silence.compareTo(LATE_AFTER) > 0)
                return WorkerHealth.LATE;
            if (this.failure() != null || (this.info != null && this.info.stalled()))
                return WorkerHealth.FAILING;
            return WorkerHealth.HEALTHY;
        }
    }

    /** The windows a worker pushed, by start, and its changes of health, oldest first, trimmed to {@link #HISTORY}. */
    private static final class History
    {
        private final Map<Instant, Map<AssetIdentity, WorkerStatus.PushedAsset>> windows = new LinkedHashMap<>();
        private final List<WorkerStatus.HealthChange> changes = new ArrayList<>();

        synchronized void pushed(List<PushedMetric> metrics, Instant at, Instant horizon)
        {
            for (PushedMetric metric : metrics)
                this.windows.computeIfAbsent(metric.window(), start -> new LinkedHashMap<>()).merge(metric.asset(), counted(metric, at), History::sum);
            this.trim(horizon);
        }

        /** Keeps the last change before the horizon: the health it tells holds until the next. */
        synchronized void health(Instant now, WorkerHealth health, Instant horizon)
        {
            if (this.changes.isEmpty() || this.changes.getLast().health() != health)
                this.changes.add(new WorkerStatus.HealthChange(now, health));
            while (this.changes.size() > 1 && !this.changes.get(1).since().isAfter(horizon))
                this.changes.removeFirst();
        }

        synchronized List<WorkerStatus.PushedWindow> windows(Instant horizon)
        {
            this.trim(horizon);
            return this.windows.entrySet().stream()
                .map(entry -> window(entry.getKey(), entry.getValue().values()))
                .toList();
        }

        synchronized List<WorkerStatus.PushedAsset> assets(Instant horizon)
        {
            this.trim(horizon);
            return this.windows.values().stream()
                .flatMap(assets -> assets.entrySet().stream())
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, History::sum))
                .values().stream()
                .sorted(Comparator.comparing(WorkerStatus.PushedAsset::environment).thenComparing(WorkerStatus.PushedAsset::asset))
                .toList();
        }

        /** By when they were pushed: the worker's clock, which tells the windows, may be off. */
        private void trim(Instant horizon)
        {
            this.windows.values().removeIf(assets -> pushedAt(assets.values()).isBefore(horizon));
        }

        private static WorkerStatus.PushedWindow window(Instant start, Collection<WorkerStatus.PushedAsset> assets)
        {
            return new WorkerStatus.PushedWindow(
                start, pushedAt(assets),
                assets.stream().mapToInt(WorkerStatus.PushedAsset::saved).sum(),
                assets.stream().mapToInt(WorkerStatus.PushedAsset::lost).sum()
            );
        }

        private static Instant pushedAt(Collection<WorkerStatus.PushedAsset> assets)
        {
            return assets.stream()
                .flatMap(asset -> Stream.of(asset.lastSavedAt(), asset.lastLostAt()))
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        }

        private static WorkerStatus.PushedAsset counted(PushedMetric metric, Instant at)
        {
            AssetIdentity asset = metric.asset();
            return metric.loss() == null
                ? new WorkerStatus.PushedAsset(asset.environmentId(), asset.id(), asset.assetType(), 1, 0, at, null, null)
                : new WorkerStatus.PushedAsset(asset.environmentId(), asset.id(), asset.assetType(), 0, 1, null, at, metric.loss());
        }

        private static WorkerStatus.PushedAsset sum(WorkerStatus.PushedAsset earlier, WorkerStatus.PushedAsset later)
        {
            return new WorkerStatus.PushedAsset(
                earlier.environment(), earlier.asset(), earlier.type(), earlier.saved() + later.saved(), earlier.lost() + later.lost(),
                later.lastSavedAt() == null ? earlier.lastSavedAt() : later.lastSavedAt(),
                later.lastLostAt() == null ? earlier.lastLostAt() : later.lastLostAt(),
                later.reason() == null ? earlier.reason() : later.reason()
            );
        }

        synchronized List<WorkerStatus.HealthChange> healthChanges()
        {
            return List.copyOf(this.changes);
        }
    }
}
