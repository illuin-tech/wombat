package tech.illuin.wombat.engine.worker;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.persistence.backend.api.store.SkippedMetrics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * The workers which called this aggregator, with what they told of themselves and their last declaration and push, see
 * {@code WorkerController} and {@code MetricController}. Held in memory: it starts empty, every worker shows up again at
 * its next declaration (every minute) and its push stats at its next push. Each replica only knows the calls it served.
 * Each worker also gets the {@code wombat.worker.declaration.age} and {@code wombat.worker.push.age} gauges, in seconds,
 * tagged with its {@code worker} id, to alert on. Its pushes and changes of health over the last {@link #HISTORY} are kept
 * too: the health is checked every minute, to catch a worker turning late or silent.
 */
@ApplicationScoped
public class WorkerRegistry
{
    /** Three missed declarations. */
    public static final Duration LATE_AFTER = Duration.ofMinutes(3);
    public static final Duration SILENT_AFTER = Duration.ofMinutes(15);
    /** How far back the pushes and changes of health of a worker are kept. */
    public static final Duration HISTORY = Duration.ofHours(6);
    /** The least time an asset may go unsampled before it is stalled, whatever its sampling interval. */
    public static final Duration MIN_STALL = Duration.ofMinutes(2);

    private static final String TAG_WORKER = "worker";

    private final Map<String, State> workers = new ConcurrentHashMap<>();
    private final Map<String, History> histories = new ConcurrentHashMap<>();
    private final Set<String> gauged = ConcurrentHashMap.newKeySet();
    private final MeterRegistry meters;
    private final Clock clock;

    @Inject
    public WorkerRegistry(MeterRegistry meters)
    {
        this(meters, Clock.systemUTC());
    }

    public WorkerRegistry(MeterRegistry meters, Clock clock)
    {
        this.meters = meters;
        this.clock = clock;
    }

    /** It told what it runs and how it is configured. */
    public void reported(String worker, WorkerInfo info)
    {
        Reported reported = new Reported(this.clock.instant(), info);
        this.update(worker, state -> new State(state.id(), reported, state.declaration(), state.declarationError(), state.push()));
    }

    /** Its declaration was accepted. */
    public void declared(String worker, List<WorkerStatus.DeclaredEnvironment> environments, int assets, Map<ServiceFamily, Integer> families)
    {
        WorkerStatus.Declaration declaration = new WorkerStatus.Declaration(this.clock.instant(), List.copyOf(environments), assets, Map.copyOf(families));
        this.update(worker, state -> new State(state.id(), state.info(), declaration, null, state.push()));
    }

    /** Its declaration was rejected, so the aggregator keeps the assets of the last accepted one. */
    public void declarationFailed(String worker, String message)
    {
        WorkerStatus.DeclarationError error = new WorkerStatus.DeclarationError(this.clock.instant(), message);
        this.update(worker, state -> new State(state.id(), state.info(), state.declaration(), error, state.push()));
    }

    public void pushed(String worker, int saved, List<SkippedMetrics> errors)
    {
        int skipped = errors.stream().mapToInt(SkippedMetrics::count).sum();
        WorkerStatus.Push push = new WorkerStatus.Push(this.clock.instant(), saved, skipped, List.copyOf(errors));
        this.history(worker).pushed(new WorkerStatus.PushSummary(push.at(), saved, skipped), this.horizon());
        this.update(worker, state -> new State(state.id(), state.info(), state.declaration(), state.declarationError(), push));
    }

    /** Records the workers turning late or silent, which no call tells. */
    @Scheduled(identity = "wombat-worker-health", every = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public void checkHealth()
    {
        Instant now = this.clock.instant();
        this.workers.values().forEach(state -> this.history(state.id()).health(now, state.health(now), this.horizon()));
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
            .map(state -> state.status(now, activeHere, this.history(state.id())))
            .toList();
    }

    private void update(String worker, UnaryOperator<State> change)
    {
        Instant now = this.clock.instant();
        State updated = this.workers.compute(worker, (id, state) -> change.apply(state == null ? new State(id, null, null, null, null) : state));
        this.history(worker).health(now, updated.health(now), this.horizon());
        if (this.gauged.add(worker))
            this.gauge(worker);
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
        Gauge.builder("wombat.worker.declaration.age", this, registry -> registry.age(worker, State::declaredAt))
            .description("Seconds since the worker's last accepted declaration of environments, NaN before the first one")
            .baseUnit("seconds")
            .tag(TAG_WORKER, worker)
            .register(this.meters);
        Gauge.builder("wombat.worker.push.age", this, registry -> registry.age(worker, State::pushedAt))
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
     * How long an asset sampled every {@code every} seconds may go unsampled before it is stalled: three missed samples,
     * and no less than {@link #MIN_STALL}, which leaves a slow source the time to time out.
     */
    public static Duration stallAfter(long every)
    {
        Duration missed = Duration.ofSeconds(every).multipliedBy(3);
        return missed.compareTo(MIN_STALL) > 0 ? missed : MIN_STALL;
    }

    private record Reported(Instant at, WorkerInfo info)
    {
        WorkerStatus.Info status(Predicate<String> activeHere)
        {
            List<WorkerStatus.Module> modules = this.info.modules().stream()
                .map(module -> new WorkerStatus.Module(module.type(), module.active(), activeHere.test(module.type())))
                .toList();
            return new WorkerStatus.Info(
                this.at, this.info.version(), this.info.instance(), this.info.startedAt(), this.info.heartbeat(),
                this.info.environmentsFile(), this.info.environmentsApi(), modules, this.sampling()
            );
        }

        /**
         * Judged when the worker told, so that a silent worker does not stall all its assets on top: an asset never
         * sampled counts from the worker's start.
         */
        private List<WorkerStatus.Sampling> sampling()
        {
            if (this.info.sampling() == null)
                return null;
            return this.info.sampling().stream()
                .map(asset -> {
                    Instant since = asset.lastAt() != null ? asset.lastAt() : this.info.startedAt();
                    boolean stalled = Duration.between(since, this.at).compareTo(stallAfter(asset.every())) > 0;
                    return new WorkerStatus.Sampling(asset.environment(), asset.asset(), asset.type(), asset.every(), asset.lastAt(), asset.lastMetrics(), stalled);
                })
                .toList();
        }

        boolean stalled()
        {
            return this.info.sampling() != null && this.sampling().stream().anyMatch(WorkerStatus.Sampling::stalled);
        }
    }

    private record State(String id, Reported info, WorkerStatus.Declaration declaration, WorkerStatus.DeclarationError declarationError, WorkerStatus.Push push)
    {
        Instant declaredAt()
        {
            return this.declaration == null ? null : this.declaration.at();
        }

        Instant pushedAt()
        {
            return this.push == null ? null : this.push.at();
        }

        Instant lastContactAt()
        {
            return Stream.of(this.info == null ? null : this.info.at(), this.declaredAt(), this.declarationError == null ? null : this.declarationError.at(), this.pushedAt())
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        }

        WorkerStatus status(Instant now, Predicate<String> activeHere, History history)
        {
            return new WorkerStatus(
                this.id, this.health(now), this.lastContactAt(),
                this.info == null ? null : this.info.status(activeHere), this.declaration, this.declarationError, this.push,
                history.pushes(), history.healthChanges()
            );
        }

        WorkerHealth health(Instant now)
        {
            Duration silence = Duration.between(this.lastContactAt(), now);
            if (silence.compareTo(SILENT_AFTER) > 0)
                return WorkerHealth.SILENT;
            if (silence.compareTo(LATE_AFTER) > 0)
                return WorkerHealth.LATE;
            if (this.declarationError != null || (this.info != null && this.info.stalled()))
                return WorkerHealth.FAILING;
            return WorkerHealth.HEALTHY;
        }
    }

    /** The pushes and changes of health of a worker, oldest first, trimmed to {@link #HISTORY}. */
    private static final class History
    {
        private final List<WorkerStatus.PushSummary> pushes = new ArrayList<>();
        private final List<WorkerStatus.HealthChange> changes = new ArrayList<>();

        synchronized void pushed(WorkerStatus.PushSummary push, Instant horizon)
        {
            this.pushes.add(push);
            this.pushes.removeIf(entry -> entry.at().isBefore(horizon));
        }

        /** Keeps the last change before the horizon: the health it tells holds until the next. */
        synchronized void health(Instant now, WorkerHealth health, Instant horizon)
        {
            if (this.changes.isEmpty() || this.changes.getLast().health() != health)
                this.changes.add(new WorkerStatus.HealthChange(now, health));
            while (this.changes.size() > 1 && !this.changes.get(1).since().isAfter(horizon))
                this.changes.removeFirst();
        }

        synchronized List<WorkerStatus.PushSummary> pushes()
        {
            return List.copyOf(this.pushes);
        }

        synchronized List<WorkerStatus.HealthChange> healthChanges()
        {
            return List.copyOf(this.changes);
        }
    }
}
