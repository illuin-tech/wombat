package tech.illuin.wombat.engine.context.asset;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetSettingsHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetSettingsHistoryRepository;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIInferredProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class AssetHistoryRecorderTest
{
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new LLMStaticModule(), new KubernetesAPIModule()));
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    private final AssetConfigHistoryRepository audit = mock(AssetConfigHistoryRepository.class);
    private final AssetProfileHistoryRepository profiles = mock(AssetProfileHistoryRepository.class);
    private final AssetSettingsHistoryRepository settings = mock(AssetSettingsHistoryRepository.class);
    private final AssetInferredProfileHistoryRepository inferred = mock(AssetInferredProfileHistoryRepository.class);
    private final AssetHistoryRecorder recorder = new AssetHistoryRecorder(this.audit, this.profiles, this.settings, this.inferred, MAPPER);

    @Test
    void persistsASnapshotOfTheAsset()
    {
        AssetEntity entity = AssetEntity.from("e1", llm());

        this.recorder.record(AssetConfigAction.UPDATE, entity);

        ArgumentCaptor<AssetConfigHistory> captor = ArgumentCaptor.forClass(AssetConfigHistory.class);
        verify(this.audit).persist(captor.capture());
        AssetConfigHistory history = captor.getValue();
        assertEquals(AssetConfigAction.UPDATE, history.action);
        assertTrue(history.snapshot.contains("\"data\""), history.snapshot);
    }

    @Test
    void recordsTheProfileAndTheSettingsOfANewAsset()
    {
        this.recorder.recordDeclared(cluster(Set.of("app")), T0);

        ArgumentCaptor<AssetProfileHistory> profile = ArgumentCaptor.forClass(AssetProfileHistory.class);
        ArgumentCaptor<AssetSettingsHistory> settings = ArgumentCaptor.forClass(AssetSettingsHistory.class);
        verify(this.profiles).append(profile.capture());
        verify(this.settings).append(settings.capture());
        assertEquals(T0, profile.getValue().validFrom);
        assertEquals(KubernetesAPIModule.TYPE.name(), profile.getValue().assetType);
        assertTrue(settings.getValue().settings.contains("\"app\""), settings.getValue().settings);
        verify(this.inferred, never()).append(any());
    }

    @Test
    void recordsNothing_whenNeitherTheProfileNorTheSettingsChanged()
    {
        Asset cluster = cluster(Set.of("app"));
        this.recorded(cluster);

        this.recorder.recordDeclared(cluster, T0.plusSeconds(60));

        verify(this.profiles, never()).append(any());
        verify(this.settings, never()).append(any());
        verify(this.inferred, never()).append(any());
    }

    @Test
    void recordsTheSettingsThatChanged_andLeavesNoInferenceStandingAfterThem()
    {
        this.recorded(cluster(Set.of("app")));
        when(this.inferred.findLatest("k8s", "e1")).thenReturn(Optional.of(AssetInferredProfileHistory.of("k8s", "e1", T0, "{\"shape\":\"cloud\"}")));

        this.recorder.recordDeclared(cluster(Set.of("app", "jobs")), T0.plusSeconds(60));

        verify(this.profiles, never()).append(any());
        verify(this.settings).append(any());
        ArgumentCaptor<AssetInferredProfileHistory> inferred = ArgumentCaptor.forClass(AssetInferredProfileHistory.class);
        verify(this.inferred).append(inferred.capture());
        assertNull(inferred.getValue().profile);
        assertEquals(T0.plusSeconds(60), inferred.getValue().validFrom);
    }

    /* The last rows, as recorded for {@code asset} */
    private void recorded(Asset asset)
    {
        var definition = MAPPER.valueToTree(asset);
        when(this.profiles.findLatest("k8s", "e1")).thenReturn(Optional.of(AssetProfileHistory.of("k8s", "e1", KubernetesAPIModule.TYPE.name(), T0, definition.get("profile").toString())));
        when(this.settings.findLatest("k8s", "e1")).thenReturn(Optional.of(AssetSettingsHistory.of("k8s", "e1", KubernetesAPIModule.TYPE.name(), T0, definition.get("settings").toString())));
    }

    private static Asset cluster(Set<String> namespaces)
    {
        return Asset.of(
            AssetIdentity.of("k8s", "e1", KubernetesAPIModule.TYPE),
            KubernetesAPIModule.TYPE,
            KubernetesAPIInferredProfile.DEFAULT,
            new KubernetesAPISettings(SecretKey.of("KUBECONFIG"), namespaces, Optional.empty(), Optional.empty(), Period.ZERO)
        );
    }

    private static Asset llm()
    {
        return Asset.of(
            AssetIdentity.of("a1", "e1", LLMStaticModule.TYPE),
            LLMStaticModule.TYPE,
            new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(new ConstantScenario())),
            Settings.NONE
        );
    }
}
