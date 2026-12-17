package tech.illuin.wombat.engine.module.runtime;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.core.evaluation.WombatProfileResolver;
import tech.illuin.wombat.core.module.ProcessorFactory;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatModule;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkerReportedProfilesTest
{
    private static final AssetType TYPE = AssetType.of("acme", "test", "cluster", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
    private static final AssetProfile INFERRED = new Full("inferred");
    private static final WombatProfileResolver RESOLVER = (identity, declared, settings) -> INFERRED;
    private static final WombatModule MODULE = new ClusterModule();
    private static final WombatModule WRAPPED = new WorkerReportedProfiles(MODULE, id -> Optional.ofNullable(Map.of("east.c", "east").get(id)));

    @Test
    void anAssetOfTheInstance_isInferredByTheModule()
    {
        assertSame(RESOLVER, resolver(asset("c", new ToInfer())));
    }

    @Test
    void anAssetOfAWorker_waitsForItsReport_whenItsProfileIsLeftToInfer() throws WombatEvaluationException
    {
        WombatProfileResolver resolver = resolver(asset("east.c", new ToInfer()));
        Full declared = new Full("declared");

        WombatEvaluationException e = assertThrows(WombatEvaluationException.class, () -> resolver.resolve(AssetIdentity.of("east.c", "e", TYPE), new ToInfer(), Settings.NONE));
        assertEquals("Waiting for worker east to report the profile of asset east.c", e.getMessage());
        assertEquals(INFERRED, resolver.resolve(AssetIdentity.of("east.c", "e", TYPE), declared, Settings.NONE));
    }

    @Test
    void theOtherProcessors_areTheModules()
    {
        assertEquals(MODULE.type(), WRAPPED.type());
        assertEquals(MODULE.profileClass(), WRAPPED.profileClass());
        assertSame(MODULE.activityResolver().orElseThrow(), WRAPPED.activityResolver().orElseThrow());
    }

    private static WombatProfileResolver resolver(Asset asset)
    {
        return WRAPPED.profileResolver().orElseThrow().create(null, asset);
    }

    private static Asset asset(String id, AssetProfile profile)
    {
        return Asset.of(AssetIdentity.of(id, "e", TYPE), TYPE, profile, Settings.NONE);
    }

    /* A cluster whose hardware is left to infer */
    private record ToInfer() implements InferableProfile {}

    private record Full(String name) implements AssetProfile {}

    private static final class ClusterModule implements WombatModule
    {
        private static final ProcessorFactory<WombatActivityResolver> ACTIVITY = (services, asset) -> (a, profile, settings, range, filter) -> Optional.empty();

        @Override
        public AssetType type()
        {
            return TYPE;
        }

        @Override
        public Optional<Class<? extends AssetProfile>> profileClass()
        {
            return Optional.of(Full.class);
        }

        @Override
        public Optional<ProcessorFactory<WombatActivityResolver>> activityResolver()
        {
            return Optional.of(ACTIVITY);
        }

        @Override
        public Optional<ProcessorFactory<WombatProfileResolver>> profileResolver()
        {
            return Optional.of((services, asset) -> RESOLVER);
        }
    }
}
