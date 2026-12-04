package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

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
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new LLMStaticModule()));
    private static final LLMStaticProfile SMALL = profile("small");
    private static final LLMStaticProfile LARGE = profile("large");

    private AssetConfigHistoryRepository repository;
    private AssetProfileHistoryRepository profiles;
    private AssetHistoryRecorder recorder;

    @BeforeEach
    void setUp()
    {
        this.repository = mock(AssetConfigHistoryRepository.class);
        this.profiles = mock(AssetProfileHistoryRepository.class);
        this.recorder = new AssetHistoryRecorder(this.repository, this.profiles);
    }

    @Test
    void persistsASnapshotOfTheAsset()
    {
        this.recorder.record(AssetConfigAction.UPDATE, entity(SMALL));

        ArgumentCaptor<AssetConfigHistory> captor = ArgumentCaptor.forClass(AssetConfigHistory.class);
        verify(this.repository).persist(captor.capture());
        AssetConfigHistory history = captor.getValue();
        assertEquals(AssetConfigAction.UPDATE, history.action);
        assertEquals("a1", history.assetId);
        assertEquals("e1", history.environmentId);
        assertTrue(history.snapshot.contains("\"id\":\"a1\""));
        assertTrue(history.snapshot.contains("\"type\":\"" + LLMStaticModule.TYPE.name() + "\""));
    }

    @Test
    void aCreationOpensAPeriodWithTheProfileOfTheDefinition() throws Exception
    {
        this.recorder.record(AssetConfigAction.CREATE, entity(SMALL));

        AssetProfileHistory opened = this.opened();
        assertEquals("a1", opened.assetId);
        assertEquals("e1", opened.environmentId);
        assertEquals(LLMStaticModule.TYPE.name(), opened.assetType);
        assertEquals(ProfileKind.DECLARED, opened.kind);
        assertEquals(profileOf(SMALL), MAPPER.readTree(opened.profile));
        assertNull(opened.validTo);
        assertEquals(this.changedAt(), opened.validFrom);
    }

    @Test
    void aChangeOfProfileOpensAnotherPeriod_andClosesTheInferredOne()
    {
        AssetProfileHistory open = period(SMALL);
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(open));

        this.recorder.record(AssetConfigAction.UPDATE, entity(LARGE));

        Instant at = this.changedAt();
        assertEquals(at, this.opened().validFrom);
        verify(this.profiles).closeOpen("a1", "e1", ProfileKind.INFERRED, at);
    }

    @Test
    void aChangeKeepingTheProfileKeepsTheOpenPeriod()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(period(SMALL)));

        AssetEntity renamed = entity(SMALL);
        renamed.name = "Renamed";
        this.recorder.record(AssetConfigAction.UPDATE, renamed);

        verify(this.profiles, never()).open(any());
        verify(this.profiles, never()).closeOpen(any(), any(), any(), any());
    }

    @Test
    void aDeletionClosesTheOpenPeriods()
    {
        this.recorder.record(AssetConfigAction.DELETE, entity(SMALL));

        Instant at = this.changedAt();
        verify(this.profiles).closeOpen("a1", "e1", ProfileKind.DECLARED, at);
        verify(this.profiles).closeOpen("a1", "e1", ProfileKind.INFERRED, at);
        verify(this.profiles, never()).open(any());
    }

    @Test
    void anUnrecognizedAssetIsRecordedWithTheProfileOfItsDefinition() throws Exception
    {
        AssetEntity entity = entity(SMALL);
        entity.properties = new UnrecognizedAsset(entity.properties.identity(), MAPPER.writeValueAsString(asset(LARGE)));
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(period(SMALL)));

        this.recorder.record(AssetConfigAction.UPDATE, entity);

        assertEquals(profileOf(LARGE), MAPPER.readTree(this.opened().profile));
    }

    @Test
    void anAssetWhoseProfileCannotBeReadKeepsItsHistory()
    {
        AssetEntity entity = entity(SMALL);
        entity.properties = new UnrecognizedAsset(entity.properties.identity(), null);
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(period(SMALL)));

        this.recorder.record(AssetConfigAction.UPDATE, entity);

        verify(this.profiles, never()).open(any());
        verify(this.profiles, never()).closeOpen(any(), any(), any(), any());
    }

    private AssetProfileHistory opened()
    {
        ArgumentCaptor<AssetProfileHistory> captor = ArgumentCaptor.forClass(AssetProfileHistory.class);
        verify(this.profiles).open(captor.capture());
        return captor.getValue();
    }

    private Instant changedAt()
    {
        ArgumentCaptor<AssetConfigHistory> captor = ArgumentCaptor.forClass(AssetConfigHistory.class);
        verify(this.repository).persist(captor.capture());
        return captor.getValue().changedAt;
    }

    private static AssetProfileHistory period(LLMStaticProfile profile)
    {
        return AssetProfileHistory.declared(entity(profile), profileOf(profile).toString(), Instant.EPOCH);
    }

    private static JsonNode profileOf(LLMStaticProfile profile)
    {
        try {
            return MAPPER.readTree(MAPPER.writeValueAsString(asset(profile))).get("profile");
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static AssetEntity entity(LLMStaticProfile profile)
    {
        return AssetEntity.from("e1", asset(profile));
    }

    private static LLMStaticAsset asset(LLMStaticProfile profile)
    {
        return new LLMStaticAsset(AssetIdentity.of("a1", "e1", LLMStaticModule.TYPE), profile);
    }

    private static LLMStaticProfile profile(String model)
    {
        return new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of(model), FRANCE, 1000, 500, List.of(new ConstantScenario()));
    }
}
