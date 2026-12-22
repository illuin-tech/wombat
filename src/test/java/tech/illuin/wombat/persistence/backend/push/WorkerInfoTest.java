package tech.illuin.wombat.persistence.backend.push;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.core.source.persistence.WombatPersistenceException;
import tech.illuin.wombat.engine.monitor.SampledAssets;
import tech.illuin.wombat.engine.module.registry.ModuleRegistry;
import tech.illuin.wombat.engine.worker.WorkerInfo;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a worker tells its aggregator about itself, from its settings and the modules it detects. */
@QuarkusTest
@TestProfile(WorkerInfoTest.WorkerProfile.class)
class WorkerInfoTest
{
    @Inject
    WombatProperties wombat;

    @Inject
    ModuleRegistry modules;

    @Inject
    WombatContextProvider context;

    @Inject
    SampledAssets sampled;

    @Inject
    WombatMetricPersister persister;

    @Test
    void info_tellsTheWorkersVersionConfigurationAndModules()
    {
        WorkerInfo info = PushBackendConfig.info(this.wombat, this.modules, this.context, this.sampled);

        assertFalse(info.version().isBlank());
        assertEquals(this.wombat.module().deployment().instanceId(), info.instance());
        assertTrue(info.startedAt().isBefore(Instant.now()));
        assertEquals(this.wombat.monitor().heartbeat().asText(), info.heartbeat());
        assertEquals(this.wombat.monitor().environmentsFile(), info.environmentsFile());
        assertTrue(info.environmentsApi());
        assertTrue(info.modules().contains(new WorkerInfo.Module(KubernetesAPIModule.TYPE.name(), true)));
        assertFalse(info.sampling().isEmpty());
    }

    /* test-cluster, from the test environments file, sampled through the persister the monitor writes to. */
    @Test
    void sampling_tellsWhenEachSampledAssetLastGotMetrics() throws WombatPersistenceException
    {
        long heartbeat = this.wombat.monitor().heartbeat().asDuration().toSeconds();
        Asset cluster = this.context.provide().environments().stream()
            .flatMap(environment -> environment.assets().stream())
            .filter(asset -> asset.identity().id().equals("test-cluster"))
            .findFirst().orElseThrow();

        this.persister.persist(cluster.identity(), cluster.type(), List.of());
        WorkerInfo.Sampling sampling = PushBackendConfig.sampling(this.wombat.monitor().heartbeat(), this.context, this.sampled).stream()
            .filter(asset -> asset.asset().equals("test-cluster"))
            .findFirst().orElseThrow();

        assertEquals(cluster.identity().environmentId(), sampling.environment());
        assertEquals(KubernetesAPIModule.TYPE.name(), sampling.type());
        assertEquals(0, sampling.every() % Math.max(1, heartbeat));
        assertTrue(sampling.every() >= Math.max(1, heartbeat));
        assertNotNull(sampling.lastAt());
        assertEquals(0, sampling.lastMetrics());
    }

    public static class WorkerProfile implements QuarkusTestProfile
    {
        @Override
        public Map<String, String> getConfigOverrides()
        {
            return Map.of(
                "wombat.mode", "worker",
                "wombat.worker.id", "info-worker",
                "wombat.worker.aggregator.url", "http://localhost:0",
                "wombat.worker.aggregator.api-key", "unused",
                "wombat.worker.environments.api", "true"
            );
        }
    }
}
