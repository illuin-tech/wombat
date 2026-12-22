package tech.illuin.wombat.engine.context.asset;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.SparseVersioned;
import tech.illuin.wombat.core.asset.Versioned.Version;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.RecordedOrigin;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.CPU;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.RAM;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIInferredProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

@QuarkusTest
class RecordedVersionHistoryTest
{
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final TimeRange ALL = TimeRange.between(T0.minus(Duration.ofDays(1)), T0.plus(Duration.ofDays(1)));
    private static final Asset ASSET = Asset.of(
        AssetIdentity.of("history-k8s", "history-env", KubernetesAPIModule.TYPE),
        KubernetesAPIModule.TYPE,
        KubernetesAPIInferredProfile.DEFAULT,
        new KubernetesAPISettings(SecretKey.of("KUBECONFIG"), Set.of(), Optional.empty(), Optional.empty(), Period.ZERO)
    );

    @Inject RecordedVersionHistory history;
    @Inject AssetHistoryRecorder recorder;
    @Inject AssetProfileHistoryRepository profiles;
    @Inject AssetInferredProfileHistoryRepository inferred;

    @BeforeEach
    void setUp()
    {
        this.clean();
        /* The asset began declaring a profile left to infer at T0 */
        QuarkusTransaction.requiringNew().run(() -> this.profiles.append(AssetProfileHistory.of("history-k8s", "history-env", KubernetesAPIModule.TYPE.name(), T0, "{\"type\":\"inferred\"}")));
    }

    @AfterEach
    void clean()
    {
        QuarkusTransaction.requiringNew().run(() -> {
            this.profiles.findByAsset("history-k8s", "history-env").forEach(this.profiles::delete);
            this.inferred.findByAsset("history-k8s", "history-env").forEach(this.inferred::delete);
        });
    }

    /* A bare server keeps its type through the database, which a profile written as a component would lose */
    @Test
    void submit_recordsFromWhenTheAssetBeganDeclaringItsProfile_andReadsItBackAsWritten()
    {
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(5)));

        SparseVersioned<ResolvedProfile> read = this.history.inferred(ASSET, ALL);

        assertEquals(List.of(new Version<>(TimeRange.between(T0, Instant.MAX), resolved(8))), read.versions());
    }

    @Test
    void submit_recordsNothing_whenUnchanged()
    {
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(5)));
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(10)));

        assertEquals(1, this.inferred.findByAsset("history-k8s", "history-env").size());
    }

    @Test
    void submit_recordsAChange_fromWhenItWasResolved()
    {
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(5)));
        this.history.submit(ASSET, resolved(16), T0.plus(Duration.ofMinutes(10)));

        assertEquals(List.of(
            new Version<>(TimeRange.between(T0, T0.plus(Duration.ofMinutes(10))), resolved(8)),
            new Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(10)), Instant.MAX), resolved(16))
        ), this.history.inferred(ASSET, ALL).versions());
    }

    /* An edit of the declared profile at T0+1h left a gap, which the next profile resolved fills from its start */
    @Test
    void submit_fillsAGapFromItsStart()
    {
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(5)));
        QuarkusTransaction.requiringNew().run(() -> this.inferred.append(AssetInferredProfileHistory.gap("history-k8s", "history-env", T0.plus(Duration.ofHours(1)))));

        this.history.submit(ASSET, resolved(16), T0.plus(Duration.ofMinutes(65)));

        assertEquals(List.of(
            new Version<>(TimeRange.between(T0, T0.plus(Duration.ofHours(1))), resolved(8)),
            new Version<>(TimeRange.between(T0.plus(Duration.ofHours(1)), Instant.MAX), resolved(16))
        ), this.history.inferred(ASSET, ALL).versions());
    }

    /* The number of pods a warning tells changes on its own: the profile keeps its row, which tells the last ones */
    @Test
    void submit_updatesTheLastRow_whenOnlyTheWarningsChanged()
    {
        ResolvedProfile rewarned = new ResolvedProfile(resolved(8).profile(), resolved(8).origin(), List.of("Sized after 11 pod(s)"));
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(5)));

        this.history.submit(ASSET, rewarned, T0.plus(Duration.ofMinutes(10)));

        assertEquals(List.of(new Version<>(TimeRange.between(T0, Instant.MAX), rewarned)), this.history.inferred(ASSET, ALL).versions());
    }

    /* A resolution still running when the asset is edited, here to declare its server itself */
    @Test
    void submit_recordsNothing_whenTheDeclaredProfileWasEditedSince()
    {
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(5)));
        Asset edited = Asset.of(ASSET.identity(), ASSET.type(), resolved(64).profile(), ASSET.settings());
        QuarkusTransaction.requiringNew().run(() -> this.recorder.recordDeclared(edited, T0.plus(Duration.ofHours(1))));

        this.history.submit(ASSET, resolved(16), T0.plus(Duration.ofMinutes(59)));

        assertEquals(List.of(new Version<>(TimeRange.between(T0, T0.plus(Duration.ofHours(1))), resolved(8))), this.history.inferred(edited, ALL).versions());
    }

    /* Sent late by a worker: it never reaches back past the last row, here the one recorded at T0+10min */
    @Test
    void submit_recordsALateProfile_fromTheLastRow()
    {
        this.history.submit(ASSET, resolved(8), T0.plus(Duration.ofMinutes(5)));
        this.history.submit(ASSET, resolved(16), T0.plus(Duration.ofMinutes(10)));

        this.history.submit(ASSET, resolved(32), T0.plus(Duration.ofMinutes(5)));

        List<Version<ResolvedProfile>> versions = this.history.inferred(ASSET, ALL).versions();
        assertEquals(new Version<>(TimeRange.between(T0, T0.plus(Duration.ofMinutes(10))), resolved(8)), versions.getFirst());
        assertEquals(new Version<>(TimeRange.between(T0.plus(Duration.ofMinutes(10)), Instant.MAX), resolved(32)), versions.getLast());
    }

    /* As kubernetes-api resolves it, with its origin read back as recorded */
    private static ResolvedProfile resolved(int vcpu)
    {
        return new ResolvedProfile(
            new KubernetesAPIBareServerProfile(FRANCE, Lifetime.ofYears(5), new CPU(1, vcpu / 2, 2, null), new RAM(1, 32), null, null, null, 3),
            RecordedOrigin.of(KubernetesProfileOrigin.NODES),
            List.of("Disks are unknown")
        );
    }
}
