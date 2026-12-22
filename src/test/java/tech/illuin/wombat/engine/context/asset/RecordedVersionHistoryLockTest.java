package tech.illuin.wombat.engine.context.asset;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.RecordedOrigin;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.CPU;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.RAM;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIInferredProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

/* On a database file: in memory, the tests share one connection, which nothing else can lock */
@QuarkusTest
@TestProfile(RecordedVersionHistoryLockTest.FileDatabase.class)
class RecordedVersionHistoryLockTest
{
    @Inject RecordedVersionHistory history;
    @Inject AssetProfileHistoryRepository profiles;
    @Inject AssetInferredProfileHistoryRepository inferred;

    @Test
    void submit_waitsForItsTurn_whileAnotherTransactionWrites() throws Exception
    {
        Asset asset = Asset.of(
            AssetIdentity.of("locked", "env", KubernetesAPIModule.TYPE),
            KubernetesAPIModule.TYPE,
            KubernetesAPIInferredProfile.DEFAULT,
            new KubernetesAPISettings(SecretKey.of("KUBECONFIG"), Set.of(), Optional.empty(), Optional.empty(), Period.ZERO)
        );
        ResolvedProfile resolved = new ResolvedProfile(
            new KubernetesAPIBareServerProfile(FRANCE, Lifetime.ofYears(5), new CPU(1, 4, 2, null), new RAM(1, 32), null, null, null, 3),
            RecordedOrigin.of(KubernetesProfileOrigin.NODES),
            List.of()
        );
        QuarkusTransaction.requiringNew().run(() -> this.profiles.append(declared("locked")));

        CountDownLatch writing = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor())
        {
            var writer = executor.submit(() -> QuarkusTransaction.requiringNew().run(() -> {
                this.profiles.append(declared("other"));
                writing.countDown();
                pause(500);
            }));
            assertTrue(writing.await(5, TimeUnit.SECONDS));

            this.history.submit(asset, resolved, Instant.now());
            writer.get();
        }

        assertEquals(1, this.inferred.findByAsset("locked", "env").size());
    }

    private static AssetProfileHistory declared(String assetId)
    {
        return AssetProfileHistory.of(assetId, "env", KubernetesAPIModule.TYPE.name(), Instant.EPOCH, "{\"type\":\"inferred\"}");
    }

    private static void pause(long millis)
    {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static class FileDatabase implements QuarkusTestProfile
    {
        @Override
        public Map<String, String> getConfigOverrides()
        {
            try {
                return Map.of("persistence.backend.sqlite.jdbc-url", "jdbc:sqlite:" + Files.createTempDirectory("wombat-lock").resolve("lock.db"));
            }
            catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
