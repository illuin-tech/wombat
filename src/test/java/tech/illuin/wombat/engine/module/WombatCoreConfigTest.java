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
import tech.illuin.wombat.engine.module.extension.AppExtensionLoader;
import tech.illuin.wombat.engine.module.extension.CoreExtensionLoader;
import tech.illuin.wombat.engine.module.runtime.CoreRuntime;
import tech.illuin.wombat.engine.module.runtime.RuntimeAssetEvaluator;
import tech.illuin.wombat.engine.module.runtime.RuntimeAssetMonitor;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

    /* By type rather than class: the test profile wires mocked subclasses of the connector modules */
    @Test
    void everyModuleIsWiredWhenNoToggleIsSet()
    {
        Set<String> expected = Stream.concat(new CoreExtensionLoader().load().stream(), new AppExtensionLoader().load().stream())
            .map(module -> module.type().name())
            .collect(Collectors.toSet());

        assertEquals(expected.size(), this.modules.size());
        assertEquals(expected, this.modules.stream().map(module -> module.type().name()).collect(Collectors.toSet()));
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
