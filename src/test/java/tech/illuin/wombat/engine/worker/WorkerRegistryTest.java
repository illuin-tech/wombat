package tech.illuin.wombat.engine.worker;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.persistence.backend.api.store.SkippedMetrics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkerRegistryTest
{
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final List<WorkerStatus.DeclaredEnvironment> ENVIRONMENTS = List.of(new WorkerStatus.DeclaredEnvironment("prod", null), new WorkerStatus.DeclaredEnvironment("lab", "research"));

    private final MutableClock clock = new MutableClock();
    private SimpleMeterRegistry meters;
    private WorkerRegistry registry;

    @BeforeEach
    void setUp()
    {
        this.meters = new SimpleMeterRegistry();
        this.registry = new WorkerRegistry(this.meters, this.clock);
    }

    @Test
    void list_isEmpty_beforeAnyCall()
    {
        assertEquals(List.of(), this.registry.list(type -> true));
    }

    @Test
    void declared_recordsTheDeclaration_andTheWorkerIsHealthy()
    {
        this.registry.declared("east", ENVIRONMENTS, 5, Map.of(ServiceFamily.LLM, 5));

        WorkerStatus status = this.registry.list(type -> true).getFirst();
        assertEquals("east", status.id());
        assertEquals(WorkerHealth.HEALTHY, status.health());
        assertEquals(new WorkerStatus.Declaration(START, ENVIRONMENTS, 5, Map.of(ServiceFamily.LLM, 5)), status.declaration());
        assertNull(status.info());
        assertEquals(START, status.lastContactAt());
        assertNull(status.push());
    }

    @Test
    void list_sortsTheWorkersById()
    {
        this.registry.declared("west", List.of(), 0, Map.of());
        this.registry.declared("east", List.of(), 0, Map.of());

        assertEquals(List.of("east", "west"), this.registry.list(type -> true).stream().map(WorkerStatus::id).toList());
    }

    @Test
    void health_turnsLate_thenSilent_withoutCalls()
    {
        this.registry.declared("east", List.of(), 0, Map.of());

        this.clock.advance(WorkerRegistry.LATE_AFTER.plusSeconds(1));
        assertEquals(WorkerHealth.LATE, this.registry.list(type -> true).getFirst().health());

        this.clock.advance(WorkerRegistry.SILENT_AFTER);
        assertEquals(WorkerHealth.SILENT, this.registry.list(type -> true).getFirst().health());
    }

    @Test
    void declarationFailed_keepsTheLastAcceptedDeclaration_untilAnotherIsAccepted()
    {
        this.registry.declared("east", ENVIRONMENTS, 5, Map.of(ServiceFamily.LLM, 5));
        this.clock.advance(Duration.ofMinutes(1));
        this.registry.declarationFailed("east", "conflict");

        WorkerStatus failing = this.registry.list(type -> true).getFirst();
        assertEquals(WorkerHealth.FAILING, failing.health());
        assertEquals(new WorkerStatus.DeclarationError(START.plusSeconds(60), "conflict"), failing.declarationError());
        assertEquals(START, failing.declaration().at());
        assertEquals(START.plusSeconds(60), failing.lastContactAt());

        this.registry.declared("east", ENVIRONMENTS, 4, Map.of(ServiceFamily.LLM, 4));
        WorkerStatus healthy = this.registry.list(type -> true).getFirst();
        assertEquals(WorkerHealth.HEALTHY, healthy.health());
        assertNull(healthy.declarationError());
    }

    /* E.g. a declaration the aggregator cannot read, refused before it gets to the registry, while the reports go through. */
    @Test
    void health_fails_whenTheWorkerCallsButItsDeclarationsDoNotGetThrough()
    {
        this.registry.declared("east", ENVIRONMENTS, 5, Map.of(ServiceFamily.LLM, 5));
        this.registry.reported("new", this.sampling());
        for (int minute = 1; minute <= 4; minute++)
        {
            this.clock.advance(Duration.ofMinutes(1));
            this.registry.reported("east", this.sampling());
            this.registry.reported("new", this.sampling());
        }

        for (WorkerStatus status : this.registry.list(type -> true))
        {
            assertEquals(WorkerHealth.FAILING, status.health(), status.id());
            assertEquals(START.plus(WorkerRegistry.LATE_AFTER), status.declarationError().at(), status.id());
        }

        this.registry.declared("east", ENVIRONMENTS, 5, Map.of(ServiceFamily.LLM, 5));
        WorkerStatus healthy = this.registry.list(type -> true).getFirst();
        assertEquals(WorkerHealth.HEALTHY, healthy.health());
        assertNull(healthy.declarationError());
    }

    @Test
    void pushed_recordsTheSavedAndSkippedMetrics()
    {
        this.registry.pushed("east", 3, List.of(new SkippedMetrics("a", "t", "No active module for asset type t", 2), new SkippedMetrics("b", "t", "No active module for asset type t", 1)));

        WorkerStatus.Push push = this.registry.list(type -> true).getFirst().push();
        assertEquals(3, push.saved());
        assertEquals(3, push.skipped());
        assertEquals(2, push.errors().size());
    }

    @Test
    void reported_recordsTheInfo_withTheModulesActiveOnTheAggregator()
    {
        this.registry.reported("east", new WorkerInfo(
            "1.2.3", "east-0", START.minusSeconds(3600), "10s", "monitored/monitored-environments.yaml", false,
            List.of(new WorkerInfo.Module("k8s", true), new WorkerInfo.Module("llm", true), new WorkerInfo.Module("off", false)),
            null
        ));

        WorkerStatus status = this.registry.list(type -> type.equals("k8s")).getFirst();
        assertEquals(WorkerHealth.HEALTHY, status.health());
        assertEquals(START, status.lastContactAt());
        assertEquals(START, status.info().at());
        assertEquals("1.2.3", status.info().version());
        assertEquals("east-0", status.info().instance());
        assertEquals(
            List.of(new WorkerStatus.Module("k8s", true, true), new WorkerStatus.Module("llm", true, false), new WorkerStatus.Module("off", false, false)),
            status.info().modules()
        );
        assertNull(status.declaration());
        assertNull(status.info().sampling());
    }

    @Test
    void reported_stallsTheAssetsNotSampledForThreeIntervals_andFailsTheWorker()
    {
        WorkerInfo.Sampling stale = new WorkerInfo.Sampling("prod", "stale", "k8s", 60, START, 3);
        this.registry.reported("east", this.sampling(new WorkerInfo.Sampling("prod", "fresh", "k8s", 60, START, 12), stale));
        this.clock.advance(Duration.ofSeconds(181));
        this.registry.declared("east", List.of(), 0, Map.of());
        this.registry.reported("east", this.sampling(new WorkerInfo.Sampling("prod", "fresh", "k8s", 60, START.plusSeconds(180), 12), stale));

        WorkerStatus status = this.registry.list(type -> true).getFirst();
        assertEquals(WorkerHealth.FAILING, status.health());
        assertEquals(
            List.of(
                new WorkerStatus.Sampling("prod", "fresh", "k8s", 60, START.plusSeconds(180), 12, false),
                new WorkerStatus.Sampling("prod", "stale", "k8s", 60, START, 3, true)
            ),
            status.info().sampling()
        );
    }

    /* Two minutes at least: an asset sampled every 10s is not stalled after 31s, its source may be timing out. */
    @Test
    void reported_givesAnAssetNeverSampledTwoMinutes_howeverLongTheWorkerRan()
    {
        WorkerInfo info = this.sampling(START.minus(Duration.ofDays(3)), new WorkerInfo.Sampling("prod", "new", "k8s", 10, null, null));
        this.registry.reported("east", info);
        assertEquals(WorkerHealth.HEALTHY, this.registry.list(type -> true).getFirst().health());

        this.clock.advance(Duration.ofSeconds(120));
        this.registry.reported("east", info);
        assertEquals(WorkerHealth.HEALTHY, this.registry.list(type -> true).getFirst().health());

        this.clock.advance(Duration.ofSeconds(1));
        this.registry.reported("east", info);
        WorkerStatus status = this.registry.list(type -> true).getFirst();
        assertEquals(WorkerHealth.FAILING, status.health());
        assertTrue(status.info().sampling().getFirst().stalled());
    }

    @Test
    void reported_doesNotStallAnAssetSampledOnTime_whenTheWorkersClockIsBehind()
    {
        for (int minute = 0; minute < 5; minute++)
        {
            Instant sampledAt = this.clock.instant().minus(Duration.ofMinutes(3));
            this.registry.declared("east", List.of(), 0, Map.of());
            this.registry.reported("east", this.sampling(new WorkerInfo.Sampling("prod", "fresh", "k8s", 10, sampledAt, 1)));
            assertEquals(WorkerHealth.HEALTHY, this.registry.list(type -> true).getFirst().health());
            this.clock.advance(Duration.ofMinutes(1));
        }
    }

    /* The worker may tell the last sample the asset had before it was deleted. */
    @Test
    void reported_givesAnAssetCreatedAgainTheTimeToBeSampled()
    {
        WorkerInfo.Sampling asset = new WorkerInfo.Sampling("prod", "again", "k8s", 10, START, 1);
        this.registry.reported("east", this.sampling(asset));
        this.clock.advance(Duration.ofHours(1));
        this.registry.declared("east", List.of(), 0, Map.of());
        this.registry.reported("east", this.sampling());
        this.clock.advance(Duration.ofMinutes(1));
        this.registry.reported("east", this.sampling(asset));

        assertEquals(WorkerHealth.HEALTHY, this.registry.list(type -> true).getFirst().health());
    }

    /* Judged when it told: a silent worker is silent, not failing to sample on top. */
    @Test
    void reported_judgesTheSamplingWhenTheWorkerTold()
    {
        this.registry.reported("east", this.sampling(new WorkerInfo.Sampling("prod", "fresh", "k8s", 60, START, 1)));
        this.clock.advance(Duration.ofMinutes(30));

        WorkerStatus status = this.registry.list(type -> true).getFirst();
        assertEquals(WorkerHealth.SILENT, status.health());
        assertFalse(status.info().sampling().getFirst().stalled());
    }

    @Test
    void pushes_keepsThePushesOfTheLastSixHours_oldestFirst()
    {
        this.registry.pushed("east", 10, List.of());
        this.clock.advance(Duration.ofHours(5));
        this.registry.pushed("east", 8, List.of(new SkippedMetrics("a", "t", "No active module for asset type t", 2)));

        assertEquals(
            List.of(new WorkerStatus.PushSummary(START, 10, 0), new WorkerStatus.PushSummary(START.plus(Duration.ofHours(5)), 8, 2)),
            this.registry.list(type -> true).getFirst().pushes()
        );

        this.clock.advance(Duration.ofHours(2));
        this.registry.pushed("east", 9, List.of());
        assertEquals(
            List.of(START.plus(Duration.ofHours(5)), START.plus(Duration.ofHours(7))),
            this.registry.list(type -> true).getFirst().pushes().stream().map(WorkerStatus.PushSummary::at).toList()
        );
    }

    /* Late is only caught by the check every minute: no call tells it. */
    @Test
    void healthHistory_recordsEachChange_fromTheCallsAndTheCheck()
    {
        this.registry.declared("east", List.of(), 0, Map.of());
        this.clock.advance(Duration.ofMinutes(1));
        this.registry.declared("east", List.of(), 0, Map.of());
        this.clock.advance(Duration.ofMinutes(2));
        this.registry.declarationFailed("east", "conflict");
        this.clock.advance(Duration.ofMinutes(4));
        this.registry.checkHealth();
        this.clock.advance(Duration.ofMinutes(1));
        this.registry.declared("east", List.of(), 0, Map.of());

        assertEquals(
            List.of(
                new WorkerStatus.HealthChange(START, WorkerHealth.HEALTHY),
                new WorkerStatus.HealthChange(START.plus(Duration.ofMinutes(3)), WorkerHealth.FAILING),
                new WorkerStatus.HealthChange(START.plus(Duration.ofMinutes(7)), WorkerHealth.LATE),
                new WorkerStatus.HealthChange(START.plus(Duration.ofMinutes(8)), WorkerHealth.HEALTHY)
            ),
            this.registry.list(type -> true).getFirst().healthHistory()
        );
    }

    /* The last change before the six hours tells the health at their start. */
    @Test
    void healthHistory_keepsTheLastChangeBeforeTheSixHours()
    {
        this.registry.declared("east", List.of(), 0, Map.of());
        this.clock.advance(Duration.ofHours(1));
        this.registry.declarationFailed("east", "conflict");
        this.clock.advance(Duration.ofHours(6));
        this.registry.declared("east", List.of(), 0, Map.of());

        assertEquals(
            List.of(WorkerHealth.FAILING, WorkerHealth.HEALTHY),
            this.registry.list(type -> true).getFirst().healthHistory().stream().map(WorkerStatus.HealthChange::health).toList()
        );
    }

    @Test
    void gauges_trackTheAgeOfTheLastDeclarationAndPush()
    {
        this.registry.declared("east", List.of(), 0, Map.of());
        this.clock.advance(Duration.ofSeconds(90));

        assertEquals(90.0, this.gauge("wombat.worker.declaration.age", "east").value());
        assertTrue(Double.isNaN(this.gauge("wombat.worker.push.age", "east").value()));

        this.registry.pushed("east", 1, List.of());
        this.clock.advance(Duration.ofSeconds(10));
        assertEquals(10.0, this.gauge("wombat.worker.push.age", "east").value());
        assertEquals(1, this.meters.find("wombat.worker.push.age").gauges().size());
    }

    @Test
    void checkHealth_forgetsAWorkerSilentForSevenDays_withItsGauges()
    {
        this.registry.declared("renamed", List.of(), 0, Map.of());
        this.clock.advance(Duration.ofDays(7));
        this.registry.declared("east", List.of(), 0, Map.of());
        this.registry.checkHealth();
        assertEquals(List.of("east", "renamed"), this.registry.list(type -> true).stream().map(WorkerStatus::id).toList());

        this.clock.advance(Duration.ofSeconds(1));
        this.registry.checkHealth();
        assertEquals(List.of("east"), this.registry.list(type -> true).stream().map(WorkerStatus::id).toList());
        assertEquals(1, this.meters.find("wombat.worker.declaration.age").gauges().size());
        assertEquals(1, this.meters.find("wombat.worker.push.age").gauges().size());

        this.registry.declared("renamed", List.of(), 0, Map.of());
        assertEquals(0.0, this.gauge("wombat.worker.declaration.age", "renamed").value());
    }

    private WorkerInfo sampling(WorkerInfo.Sampling... assets)
    {
        return this.sampling(START.minusSeconds(3600), assets);
    }

    private WorkerInfo sampling(Instant startedAt, WorkerInfo.Sampling... assets)
    {
        return new WorkerInfo("1.2.3", "east-0", startedAt, "10s", null, false, List.of(), List.of(assets));
    }

    private Gauge gauge(String name, String worker)
    {
        return this.meters.get(name).tag("worker", worker).gauge();
    }

    private static final class MutableClock extends Clock
    {
        private Instant now = START;

        void advance(Duration duration)
        {
            this.now = this.now.plus(duration);
        }

        @Override
        public ZoneOffset getZone()
        {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone)
        {
            return this;
        }

        @Override
        public Instant instant()
        {
            return this.now;
        }
    }
}
