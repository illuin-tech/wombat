package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.engine.context.asset.AssetDefinitions.Parts;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIAsset;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIProfile;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class AssetHistoryRecorderTest
{
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new LLMStaticModule(), new LLMVertexAIModule()));
    private static final AssetDefinitions DEFINITIONS = new AssetDefinitions(MAPPER);
    private static final LLMStaticProfile SMALL = profile("small");
    private static final LLMStaticProfile LARGE = profile("large");

    private AssetProfileHistoryRepository profiles;
    private AssetConfigurationHistoryRepository configurations;
    private AssetHistoryRecorder recorder;

    @BeforeEach
    void setUp()
    {
        this.profiles = mock(AssetProfileHistoryRepository.class);
        this.configurations = mock(AssetConfigurationHistoryRepository.class);
        this.recorder = new AssetHistoryRecorder(this.profiles, this.configurations, DEFINITIONS);
    }

    @Test
    void aCreationStoresTheBase_andOpensAPeriodOfTheProfileAndOfTheConfiguration() throws Exception
    {
        AssetEntity entity = entity(vertex("projects/a", null));

        this.recorder.record(AssetConfigAction.CREATE, entity);

        JsonNode base = MAPPER.readTree(entity.base);
        assertFalse(base.has("profile"));
        assertFalse(base.has("resourceName"));
        assertTrue(base.has("googleUrl"));
        AssetProfileHistory declared = this.openedProfile();
        assertEquals(MAPPER.readTree(MAPPER.writeValueAsString(vertex("projects/a", null).profile())), MAPPER.readTree(declared.profile));
        assertEquals(MAPPER.readTree("{\"resourceName\":\"projects/a\"}"), MAPPER.readTree(this.openedConfiguration().configuration));
    }

    @Test
    void anAssetWhoseResolversReadNoConfigurationHasNoConfigurationPeriod()
    {
        this.recorder.record(AssetConfigAction.CREATE, entity(asset(SMALL)));

        this.openedProfile();
        verify(this.configurations, never()).open(any());
    }

    @Test
    void aChangeOfProfileOpensAnotherPeriod_andClosesTheInferredOne()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(asset(SMALL))));

        this.recorder.record(AssetConfigAction.UPDATE, entity(asset(LARGE)));

        this.openedProfile();
        verify(this.configurations, never()).open(any());
        verify(this.profiles).closeOpen(eq("a1"), eq("e1"), eq(ProfileKind.INFERRED), any());
    }

    @Test
    void aChangeOfConfigurationOpensAnotherPeriod_andClosesTheInferredProfile()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(vertex("projects/a", null))));
        when(this.configurations.findOpen("a1", "e1")).thenReturn(Optional.of(configured(vertex("projects/a", null))));

        this.recorder.record(AssetConfigAction.UPDATE, entity(vertex("projects/b", null)));

        verify(this.profiles, never()).open(any());
        assertTrue(this.openedConfiguration().configuration.contains("projects/b"));
        // What was inferred was inferred within the former namespaces or scope
        verify(this.profiles).closeOpen(eq("a1"), eq("e1"), eq(ProfileKind.INFERRED), any());
    }

    @Test
    void aChangeOfProfileOrConfigurationMarksTheAssetUpdated_aChangeOfNeitherDoesNot()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(vertex("projects/a", null))));
        when(this.configurations.findOpen("a1", "e1")).thenReturn(Optional.of(configured(vertex("projects/a", null))));
        AssetEntity unchanged = entity(vertex("projects/a", null));
        AssetEntity reconfigured = entity(vertex("projects/b", null));

        this.recorder.record(AssetConfigAction.UPDATE, unchanged);
        this.recorder.record(AssetConfigAction.UPDATE, reconfigured);

        // The row of an asset whose base changes is marked updated when stored
        assertNull(unchanged.updatedAt);
        assertEquals(this.openedConfiguration().validFrom, reconfigured.updatedAt);
    }

    @Test
    void aChangeOfAnotherSettingOnlyStoresTheBase()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(vertex("projects/a", null))));
        when(this.configurations.findOpen("a1", "e1")).thenReturn(Optional.of(configured(vertex("projects/a", null))));
        AssetEntity entity = entity(vertex("projects/a", "http://proxy:3128"));

        this.recorder.record(AssetConfigAction.UPDATE, entity);

        assertTrue(entity.base.contains("http://proxy:3128"));
        verify(this.profiles, never()).open(any());
        verify(this.configurations, never()).open(any());
        verify(this.profiles, never()).closeOpen(any(), any(), eq(ProfileKind.INFERRED), any());
    }

    @Test
    void aDeletionClosesTheOpenPeriods()
    {
        this.recorder.record(AssetConfigAction.DELETE, entity(vertex("projects/a", null)));

        verify(this.profiles).closeOpen(eq("a1"), eq("e1"), eq(ProfileKind.DECLARED), any());
        verify(this.profiles).closeOpen(eq("a1"), eq("e1"), eq(ProfileKind.INFERRED), any());
        verify(this.configurations).closeOpen(eq("a1"), eq("e1"), any());
        verify(this.profiles, never()).open(any());
    }

    @Test
    void anUnrecognizedAssetIsRecordedWithTheProfileOfItsDefinition_andNoConfiguration() throws Exception
    {
        AssetEntity entity = entity(asset(SMALL));
        entity.properties = new UnrecognizedAsset(entity.properties.identity(), MAPPER.writeValueAsString(asset(LARGE)));
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(asset(SMALL))));

        this.recorder.record(AssetConfigAction.UPDATE, entity);

        assertEquals(MAPPER.readTree(MAPPER.writeValueAsString(LARGE)), MAPPER.readTree(this.openedProfile().profile));
        assertFalse(MAPPER.readTree(entity.base).has("profile"));
        verify(this.configurations, never()).findOpen(any(), any());
    }

    private AssetProfileHistory openedProfile()
    {
        ArgumentCaptor<AssetProfileHistory> captor = ArgumentCaptor.forClass(AssetProfileHistory.class);
        verify(this.profiles).open(captor.capture());
        return captor.getValue();
    }

    private AssetConfigurationHistory openedConfiguration()
    {
        ArgumentCaptor<AssetConfigurationHistory> captor = ArgumentCaptor.forClass(AssetConfigurationHistory.class);
        verify(this.configurations).open(captor.capture());
        return captor.getValue();
    }

    /* Recorded as the recorder records them: the parts of the asset's definition */
    private static AssetProfileHistory declared(Asset asset)
    {
        Parts parts = DEFINITIONS.split(asset);
        return AssetProfileHistory.of(entity(asset), parts.profile(), Instant.EPOCH);
    }

    private static AssetConfigurationHistory configured(Asset asset)
    {
        Parts parts = DEFINITIONS.split(asset);
        return AssetConfigurationHistory.of(entity(asset), parts.configuration(), Instant.EPOCH);
    }

    private static AssetEntity entity(Asset asset)
    {
        return AssetEntity.from("e1", asset);
    }

    private static LLMStaticAsset asset(LLMStaticProfile profile)
    {
        return new LLMStaticAsset(AssetIdentity.of("a1", "e1", LLMStaticModule.TYPE), profile);
    }

    private static LLMVertexAIAsset vertex(String resourceName, String proxyUrl)
    {
        return new LLMVertexAIAsset(
            AssetIdentity.of("a1", "e1", LLMVertexAIModule.TYPE), "https://monitoring.googleapis.com", resourceName, null, proxyUrl,
            new LLMVertexAIProfile(500, List.of("gemini-2.5-flash"))
        );
    }

    private static LLMStaticProfile profile(String model)
    {
        return new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of(model), FRANCE, 1000, 500, List.of(new ConstantScenario()));
    }
}
