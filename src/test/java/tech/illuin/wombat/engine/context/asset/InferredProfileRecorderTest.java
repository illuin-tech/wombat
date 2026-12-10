package tech.illuin.wombat.engine.context.asset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.context.ResolvedContext;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.engine.context.asset.InferredProfileRecorder.Outcome;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;
import tech.illuin.wombat.persistence.backend.push.InferredProfilePush;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class InferredProfileRecorderTest
{
    private static final LLMStaticProfile DECLARED = new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(new ConstantScenario()));
    private static final RecordedProfile CLOUD = new RecordedProfile("wombat.server.v1", "{\"shape\":\"cloud\",\"instanceType\":\"m5.xlarge\"}");
    private static final RecordedProfile BARE = new RecordedProfile("wombat.server.v1", "{\"shape\":\"bare\"}");
    private static final Instant DECLARED_FROM = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

    private AssetEvaluator evaluator;
    private AssetProfileHistoryRepository profiles;
    private LLMStaticAsset asset;
    private LLMStaticAsset other;
    private InferredProfileRecorder recorder;

    @BeforeEach
    void setUp()
    {
        this.evaluator = mock(AssetEvaluator.class);
        this.profiles = mock(AssetProfileHistoryRepository.class);
        this.asset = asset("a1");
        this.other = asset("a2");
        this.recorder = this.recorder(Set.of(), Optional.empty());
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(this.asset, 7L)));
        when(this.profiles.findOpen("a2", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(this.other, 8L)));
    }

    @Test
    void store_recordsAFirstInferredProfileFromThen_asTheResolverRecordsIt_underTheOpenDeclaredOne()
    {
        assertEquals(Outcome.RECORDED, this.recorder.store("a1", "e1", CLOUD, NOW));

        AssetProfileHistory opened = this.opened();
        assertEquals(ProfileKind.INFERRED, opened.kind);
        assertEquals(7L, opened.declaredId);
        assertEquals(NOW, opened.validFrom);
        assertEquals(CLOUD, opened.recorded());
    }

    @Test
    void store_keepsTheOpenOne_forTheSameProfile()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.INFERRED)).thenReturn(Optional.of(inferred(declared(this.asset, 7L), CLOUD, DECLARED_FROM)));

        assertEquals(Outcome.UNCHANGED, this.recorder.store("a1", "e1", CLOUD, NOW));

        verify(this.profiles, never()).open(any());
    }

    @Test
    void store_recordsAnotherProfile()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.INFERRED)).thenReturn(Optional.of(inferred(declared(this.asset, 7L), CLOUD, DECLARED_FROM)));

        assertEquals(Outcome.RECORDED, this.recorder.store("a1", "e1", BARE, NOW));

        assertEquals(BARE, this.opened().recorded());
    }

    @Test
    void store_recordsAgainTheSameProfile_inferredFromAnotherDeclaredOne()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.INFERRED)).thenReturn(Optional.of(inferred(declared(this.asset, 6L), CLOUD, DECLARED_FROM)));

        this.recorder.store("a1", "e1", CLOUD, NOW);

        assertEquals(7L, this.opened().declaredId);
    }

    @Test
    void store_recordsNothing_withoutAnOpenDeclaredProfile()
    {
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.empty());

        assertEquals(Outcome.NO_DECLARED_PROFILE, this.recorder.store("a1", "e1", CLOUD, NOW));

        verify(this.profiles, never()).open(any());
    }

    /* E.g. a worker's clock behind the aggregator's, or a profile sent late */
    @Test
    void store_neverRecordsFromBeforeTheDeclaredProfile_norBeforeTheOneRecordedLast()
    {
        Instant lastRecorded = NOW.plusSeconds(60);
        assertEquals(Outcome.RECORDED, this.recorder.store("a1", "e1", CLOUD, DECLARED_FROM.minusSeconds(60)));
        assertEquals(DECLARED_FROM, this.opened().validFrom);

        AssetProfileHistoryRepository profiles = mock(AssetProfileHistoryRepository.class);
        when(profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(declared(this.asset, 7L)));
        when(profiles.findOpen("a1", "e1", ProfileKind.INFERRED)).thenReturn(Optional.of(inferred(declared(this.asset, 7L), CLOUD, lastRecorded)));
        new InferredProfileRecorder(() -> null, this.evaluator, profiles, Set::of, Optional.empty()).store("a1", "e1", BARE, NOW);
        ArgumentCaptor<AssetProfileHistory> captor = ArgumentCaptor.forClass(AssetProfileHistory.class);
        verify(profiles).open(captor.capture());
        assertEquals(lastRecorded, captor.getValue().validFrom);
    }

    @Test
    void record_recordsWhatTheResolversRecord_andNothingForAnAssetTheyRecordNothingFor() throws WombatEvaluationException
    {
        when(this.evaluator.recordProfile(this.asset)).thenReturn(Optional.of(CLOUD));
        when(this.evaluator.recordProfile(this.other)).thenReturn(Optional.empty());

        this.recorder.record();

        assertEquals(7L, this.opened().declaredId);
    }

    @Test
    void record_leavesTheOthersRecorded_whenAnAssetFailsToBeInferred() throws WombatEvaluationException
    {
        when(this.evaluator.recordProfile(this.asset)).thenThrow(new WombatEvaluationException("cluster unreachable"));
        when(this.evaluator.recordProfile(this.other)).thenReturn(Optional.of(CLOUD));

        this.recorder.record();

        assertEquals(8L, this.opened().declaredId);
    }

    /* The aggregator does not reach its workers' environments: they send what they infer */
    @Test
    void record_onAnAggregator_infersNotTheAssetsOfItsWorkers() throws WombatEvaluationException
    {
        when(this.evaluator.recordProfile(this.other)).thenReturn(Optional.of(CLOUD));

        this.recorder(Set.of("a1"), Optional.empty()).record();

        verify(this.evaluator, never()).recordProfile(this.asset);
        assertEquals(8L, this.opened().declaredId);
    }

    @Test
    void record_onAWorker_sendsEveryInferredProfileToTheAggregator_andRecordsNone() throws WombatEvaluationException
    {
        InferredProfilePush push = mock(InferredProfilePush.class);
        when(this.evaluator.recordProfile(this.asset)).thenReturn(Optional.of(CLOUD));
        when(this.evaluator.recordProfile(this.other)).thenReturn(Optional.of(BARE));

        this.recorder(Set.of("a1"), Optional.of(push)).record();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<InferredProfileSample>> captor = ArgumentCaptor.forClass(List.class);
        verify(push).push(captor.capture());
        assertEquals(List.of(this.asset.identity(), this.other.identity()), captor.getValue().stream().map(InferredProfileSample::asset).toList());
        assertEquals(List.of(CLOUD, BARE), captor.getValue().stream().map(InferredProfileSample::profile).toList());
        verify(this.profiles, never()).open(any());
    }

    private InferredProfileRecorder recorder(Set<String> workerOwned, Optional<InferredProfilePush> push)
    {
        return new InferredProfileRecorder(
            () -> new ResolvedContext(List.of(new Environment("e1", List.of(this.asset, this.other)))), this.evaluator, this.profiles, () -> workerOwned, push
        );
    }

    private AssetProfileHistory opened()
    {
        ArgumentCaptor<AssetProfileHistory> captor = ArgumentCaptor.forClass(AssetProfileHistory.class);
        verify(this.profiles).open(captor.capture());
        return captor.getValue();
    }

    private static AssetProfileHistory declared(LLMStaticAsset asset, long id)
    {
        AssetProfileHistory declared = AssetProfileHistory.of(AssetEntity.from("e1", asset), "{}", DECLARED_FROM);
        declared.id = id;
        return declared;
    }

    private static AssetProfileHistory inferred(AssetProfileHistory declared, RecordedProfile recorded, Instant from)
    {
        return AssetProfileHistory.inferred(declared, recorded, from);
    }

    private static LLMStaticAsset asset(String id)
    {
        return new LLMStaticAsset(AssetIdentity.of(id, "e1", LLMStaticModule.TYPE), DECLARED);
    }
}
