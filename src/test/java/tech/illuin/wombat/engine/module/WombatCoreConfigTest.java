package tech.illuin.wombat.engine.module;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.source.AssetMonitor;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluator;
import tech.illuin.wombat.engine.module.runtime.CoreRuntime;
import tech.illuin.wombat.engine.module.runtime.RuntimeAssetEvaluator;
import tech.illuin.wombat.engine.module.runtime.RuntimeAssetMonitor;
import tech.illuin.wombat.module.boavizta.BoaviztaModule;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.kepler.KeplerModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_metrics.KubernetesMetricsModule;
import tech.illuin.wombat.engine.module.library.kubernetes_simulated.KubernetesSimulatedModule;
import tech.illuin.wombat.module.kubernetes_static.KubernetesStaticModule;
import tech.illuin.wombat.module.llm_anthropic.LLMAnthropicModule;
import tech.illuin.wombat.module.llm_metrics.LLMMetricsModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.engine.module.library.llm_simulated.LLMSimulatedModule;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Augmentation already fails the build on an unsatisfied dependency, so this guards the step after: that the beans
 * assemble into something usable.
 * <p>
 * {@link AssetEvaluator} and {@link AssetMonitor} are resolved through {@link Instance} rather than injected
 * directly. Both are built by walking the {@code WombatContextProvider}, which reads the assets through Panache, so
 * creating either outside a transaction or request context throws {@code ContextNotActiveException}. The controllers
 * are safe because a JAX-RS request context is always active there — but any eager injection point is not.
 */
@QuarkusTest
class WombatCoreConfigTest
{
    @Inject CoreRuntime runtime;
    @Inject WombatMetricPersister persister;
    @Inject SecretResolver secretResolver;
    @Inject Instance<AssetEvaluator> calculator;
    @Inject Instance<AssetMonitor> monitor;
    @Inject List<WombatModule> modules;

    @Test
    void theContextFreeEntryPointsAreWired()
    {
        assertNotNull(this.runtime);
        assertNotNull(this.persister);
        assertNotNull(this.secretResolver);
    }

    @Test
    void bothServiceFamiliesAreServedByFamilyModules()
    {
        for (ServiceFamily family : Set.of(ServiceFamily.KUBERNETES_CONTAINER, ServiceFamily.LLM))
        {
            List<WombatModule> serving = this.modules.stream()
                .filter(module -> module.type() instanceof FamilyType type && type.family() == family)
                .toList();

            assertTrue(serving.stream().anyMatch(module -> module.activityResolver().isPresent()), family.name());
            assertTrue(serving.stream().anyMatch(module -> module.impactResolver().isPresent()), family.name());
        }
    }

    @Test
    void everyModuleIsWiredWhenNoToggleIsSet()
    {
        assertEquals(13, this.modules.size());
        assertTrue(this.modules.stream().anyMatch(KubernetesAPIModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(KeplerModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(KubernetesSimulatedModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(KubernetesStaticModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(LLMPrometheusModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(LLMSimulatedModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(LLMStaticModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(LLMAnthropicModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(LLMVertexAIModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(KubernetesMetricsModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(LLMMetricsModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(BoaviztaModule.class::isInstance));
        assertTrue(this.modules.stream().anyMatch(EcologitsModule.class::isInstance));
    }

    @Test
    void theRuntimeIsDeployedWithEveryEnabledModuleAtStartup()
    {
        assertEquals(this.modules.size(), this.runtime.current().modules().size());
        assertTrue(this.runtime.current().missing().isEmpty());
    }

    @Test
    @Transactional
    void theCalculatorResolvesAgainstThePersistedContext()
    {
        AssetEvaluator evaluator = this.calculator.get();
        assertInstanceOf(RuntimeAssetEvaluator.class, evaluator);
        assertInstanceOf(CachedAssetEvaluator.class, this.runtime.current().evaluator());
    }

    @Test
    @Transactional
    void theMonitorResolvesAgainstThePersistedContext()
    {
        // Deliberately not triggered: sampling dials the real clusters in the monitored-environments file, which
        // would make this a live integration test. That the monitor gets a source per sourceable asset — rather
        // than being a bare instance that samples nothing — is covered by WombatCoreTest in core.
        assertInstanceOf(RuntimeAssetMonitor.class, this.monitor.get());
    }
}
