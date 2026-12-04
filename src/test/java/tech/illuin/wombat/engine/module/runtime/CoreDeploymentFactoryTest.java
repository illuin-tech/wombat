package tech.illuin.wombat.engine.module.runtime;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.module.WombatServices;
import tech.illuin.wombat.core.module.MetricResolvers;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.FamilyType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.context.ProfileHistory;
import tech.illuin.wombat.core.context.ResolvedContext;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.core.secret.SecretResolver;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluator;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluatorProperties;
import tech.illuin.wombat.engine.module.library.kubernetes_simulated.KubernetesSimulatedModule;
import tech.illuin.wombat.engine.module.library.llm_simulated.LLMSimulatedModule;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CoreDeploymentFactoryTest
{
    private static final String K8S = KubernetesSimulatedModule.TYPE.name();
    private static final String LLM = LLMSimulatedModule.TYPE.name();

    @Test
    void onlyTheRequestedModulesAreDeployed()
    {
        CoreDeployment deployment = factory(true).create(1, "id", List.of(LLM));

        assertEquals(Set.of(LLMSimulatedModule.TYPE), deployment.types());
        assertTrue(deployment.missing().isEmpty());
        deployment.close();
    }

    @Test
    void aRequestedTypeWithNoDetectedModuleIsReportedMissing()
    {
        CoreDeployment deployment = factory(true).create(1, "id", List.of(K8S, "acme.unknown"));

        assertEquals(Set.of(KubernetesSimulatedModule.TYPE), deployment.types());
        assertEquals(Set.of("acme.unknown"), deployment.missing());
        deployment.close();
    }

    @Test
    void theFamilyModulesAreTriedInTheRequestedOrder_notTheDetectionOrder() throws WombatActivityException
    {
        FamilyModule first = new FamilyModule("first");
        FamilyModule second = new FamilyModule("second");
        List<WombatModule> detected = List.of(new BareModule(), first, second);
        BareAsset asset = new BareAsset(AssetIdentity.of("a1", "e1", BareModule.TYPE), null);
        TimeRange range = TimeRange.between(Instant.EPOCH, Instant.EPOCH.plus(Duration.ofHours(1)));

        CoreDeployment deployment = factory(false, detected).create(1, "id", List.of(BareModule.TYPE.name(), second.type().name(), first.type().name()));
        deployment.evaluator().computeActivity(asset, asset.profile(), range, null);

        assertEquals(0, first.builds.get());
        assertEquals(1, second.builds.get());
        assertEquals(List.of(BareModule.TYPE.name(), second.type().name(), first.type().name()), deployment.modules().stream().map(module -> module.type().name()).toList());
        deployment.close();
    }

    @Test
    void theServedEvaluatorIsCachedWhenTheCacheIsEnabled()
    {
        CoreDeployment deployment = factory(true).create(1, "id", List.of(K8S, LLM));

        assertInstanceOf(CachedAssetEvaluator.class, deployment.evaluator());
        deployment.close();
    }

    @Test
    void theServedEvaluatorIsNotCachedWhenTheCacheIsDisabled()
    {
        CoreDeployment deployment = factory(false).create(1, "id", List.of(K8S, LLM));

        assertFalse(deployment.evaluator() instanceof CachedAssetEvaluator);
        deployment.close();
    }

    @Test
    void newEvaluatorBuildsAnUncachedEvaluatorOfItsOwnOnEachCall()
    {
        CoreDeployment deployment = factory(true).create(1, "id", List.of(K8S, LLM));

        try (AssetEvaluator first = deployment.newEvaluator(); AssetEvaluator second = deployment.newEvaluator()) {
            assertFalse(first instanceof CachedAssetEvaluator);
            assertNotSame(deployment.evaluator(), first);
            assertNotSame(first, second);
        }
        deployment.close();
    }

    @Test
    void aNewEvaluatorBuildsItsOwnComponents_andClosingItLeavesTheModulesOpen() throws WombatActivityException
    {
        CountingModule module = new CountingModule();
        CoreDeployment deployment = factory(true, List.of(module)).create(1, "id", List.of(CountingModule.TYPE.name()));
        CountedAsset asset = new CountedAsset(AssetIdentity.of("a1", "e1", CountingModule.TYPE), null);
        TimeRange range = TimeRange.between(Instant.EPOCH, Instant.EPOCH.plus(Duration.ofHours(1)));

        deployment.evaluator().computeActivity(asset, asset.profile(), range, null);
        try (AssetEvaluator evaluator = deployment.newEvaluator()) {
            evaluator.computeActivity(asset, asset.profile(), range, null);
        }

        assertEquals(2, module.builds.get());
        assertFalse(module.closed);
        deployment.close();
    }

    @Test
    void eachDeploymentGetsItsOwnMonitorAndEvaluatorButSharesTheModules()
    {
        CoreDeploymentFactory factory = factory(true);
        CoreDeployment first = factory.create(1, "id", List.of(K8S));
        CoreDeployment second = factory.create(1, "id", List.of(K8S));

        assertNotSame(first.monitor(), second.monitor());
        assertNotSame(first.evaluator(), second.evaluator());
        assertSame(first.modules().getFirst(), second.modules().getFirst());
        first.close();
        second.close();
    }

    private static CoreDeploymentFactory factory(boolean cache)
    {
        return factory(cache, List.of(new KubernetesSimulatedModule(), new LLMSimulatedModule()));
    }

    private static CoreDeploymentFactory factory(boolean cache, List<WombatModule> modules)
    {
        return new CoreDeploymentFactory(
            () -> new ResolvedContext(List.of()),
            new WombatServices(SecretResolver.standard(), new MetricResolvers(mock(KubernetesMetricResolver.class), mock(LLMMetricResolver.class)), TermResolver.DIRECT, List.of()),
            (identity, type, metrics) -> {},
            ProfileHistory.CURRENT,
            modules,
            new CacheProperties(cache, 1000L, Duration.ofMinutes(10), List.of())
        );
    }

    private record CacheProperties(
        boolean enabled,
        long maximumSize,
        Duration expireAfterWrite,
        List<ResolverCacheProperties> activityResolverCaches
    ) implements CachedAssetEvaluatorProperties {}

    /* Counts the activity-resolvers it builds, which tells whether two evaluators share their components */
    private static final class CountingModule implements WombatModule
    {
        static final AssetType TYPE = AssetType.of("acme", "test", "counting", ActivityRegime.MODELED, ServiceFamily.LLM);

        final AtomicInteger builds = new AtomicInteger();
        boolean closed;

        @Override
        public AssetType type()
        {
            return TYPE;
        }

        @Override
        public Optional<Class<? extends Asset>> assetClass()
        {
            return Optional.of(CountedAsset.class);
        }

        @Override
        public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
        {
            return Optional.of((services, asset) -> {
                this.builds.incrementAndGet();
                return (a, profile, range, filter) -> Optional.empty();
            });
        }

        @Override
        public void close()
        {
            this.closed = true;
        }
    }

    /* An asset-type of no activity-resolver of its own, so that its family's modules are tried for its assets */
    private static final class BareModule implements WombatModule
    {
        static final AssetType TYPE = AssetType.of("acme", "test", "bare", ActivityRegime.MODELED, ServiceFamily.LLM);

        @Override
        public AssetType type()
        {
            return TYPE;
        }

        @Override
        public Optional<Class<? extends Asset>> assetClass()
        {
            return Optional.of(BareAsset.class);
        }
    }

    /* Accepts every asset of its family, so that only the first one tried builds an activity-resolver */
    private static final class FamilyModule implements WombatModule
    {
        final FamilyType type;
        final AtomicInteger builds = new AtomicInteger();

        FamilyModule(String localName)
        {
            this.type = FamilyType.of("acme", "test", localName, ServiceFamily.LLM);
        }

        @Override
        public FamilyType type()
        {
            return this.type;
        }

        @Override
        public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
        {
            return Optional.of((services, asset) -> {
                this.builds.incrementAndGet();
                return (a, profile, range, filter) -> Optional.empty();
            });
        }
    }

    private record CountedAsset(AssetIdentity identity, AssetProfile profile) implements Asset
    {
        @Override
        public AssetType type()
        {
            return CountingModule.TYPE;
        }
    }

    private record BareAsset(AssetIdentity identity, AssetProfile profile) implements Asset
    {
        @Override
        public AssetType type()
        {
            return BareModule.TYPE;
        }
    }
}
