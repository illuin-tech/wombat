package tech.illuin.wombat.engine.context.asset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.context.ResolvedContext;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.evaluation.WombatEvaluationException;
import tech.illuin.wombat.engine.context.asset.InferredProfileCodec.Encoded;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;
import static tech.illuin.wombat.engine.context.asset.InferredProfileCodecTest.BARE;
import static tech.illuin.wombat.engine.context.asset.InferredProfileCodecTest.CLOUD;

class InferredProfileRecorderTest
{
    private static final InferredProfileCodec CODEC = new InferredProfileCodec(List.of(new LLMStaticModule()));
    private static final LLMStaticProfile DECLARED = new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(new ConstantScenario()));
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

    private AssetEvaluator evaluator;
    private AssetProfileHistoryRepository profiles;
    private LLMStaticAsset asset;
    private InferredProfileRecorder recorder;
    private AssetProfileHistory declared;

    @BeforeEach
    void setUp()
    {
        this.evaluator = mock(AssetEvaluator.class);
        this.profiles = mock(AssetProfileHistoryRepository.class);
        this.asset = asset("a1");
        this.recorder = new InferredProfileRecorder(
            () -> new ResolvedContext(List.of(new Environment("e1", List.of(this.asset)))), this.evaluator, this.profiles, CODEC, true
        );
        this.declared = AssetProfileHistory.declared(AssetEntity.from("e1", this.asset), "{}", Instant.EPOCH);
        this.declared.id = 7L;
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(this.declared));
    }

    @Test
    void aFirstInferredProfileOpensAPeriodFromNow_inferredFromTheOpenDeclaredOne() throws WombatEvaluationException
    {
        when(this.evaluator.inferProfile(this.asset)).thenReturn(Optional.of(CLOUD));

        this.recorder.record(this.asset, NOW);

        AssetProfileHistory opened = this.opened();
        assertEquals(ProfileKind.INFERRED, opened.kind);
        assertEquals(7L, opened.declaredId);
        assertEquals(NOW, opened.validFrom);
        assertEquals(Optional.of(CLOUD), CODEC.decode(opened.profileClass, opened.profile));
    }

    @Test
    void theSameProfileKeepsTheOpenPeriod() throws WombatEvaluationException
    {
        when(this.evaluator.inferProfile(this.asset)).thenReturn(Optional.of(CLOUD));
        when(this.profiles.findOpen("a1", "e1", ProfileKind.INFERRED)).thenReturn(Optional.of(this.inferred(CLOUD, 7L)));

        this.recorder.record(this.asset, NOW);

        verify(this.profiles, never()).open(any());
    }

    @Test
    void anotherProfileOpensAnotherPeriod() throws WombatEvaluationException
    {
        when(this.evaluator.inferProfile(this.asset)).thenReturn(Optional.of(BARE));
        when(this.profiles.findOpen("a1", "e1", ProfileKind.INFERRED)).thenReturn(Optional.of(this.inferred(CLOUD, 7L)));

        this.recorder.record(this.asset, NOW);

        assertEquals(Optional.of(BARE), CODEC.decode(this.opened().profileClass, this.opened().profile));
    }

    @Test
    void theSameProfileInferredFromAnotherDeclaredOneOpensAnotherPeriod() throws WombatEvaluationException
    {
        when(this.evaluator.inferProfile(this.asset)).thenReturn(Optional.of(CLOUD));
        when(this.profiles.findOpen("a1", "e1", ProfileKind.INFERRED)).thenReturn(Optional.of(this.inferred(CLOUD, 6L)));

        this.recorder.record(this.asset, NOW);

        assertEquals(7L, this.opened().declaredId);
    }

    @Test
    void aProfileThatIsNotInferredIsNotRecorded() throws WombatEvaluationException
    {
        when(this.evaluator.inferProfile(this.asset)).thenReturn(Optional.of(DECLARED));

        this.recorder.record(this.asset, NOW);

        verify(this.profiles, never()).open(any());
    }

    @Test
    void anAssetWithNoDeclaredPeriodIsNotRecorded() throws WombatEvaluationException
    {
        when(this.evaluator.inferProfile(this.asset)).thenReturn(Optional.of(CLOUD));
        when(this.profiles.findOpen("a1", "e1", ProfileKind.DECLARED)).thenReturn(Optional.empty());

        this.recorder.record(this.asset, NOW);

        verify(this.profiles, never()).open(any());
    }

    @Test
    void anAssetFailingToBeInferredLeavesTheOthersRecorded() throws WombatEvaluationException
    {
        LLMStaticAsset other = asset("a2");
        InferredProfileRecorder recorder = new InferredProfileRecorder(
            () -> new ResolvedContext(List.of(new Environment("e1", List.of(this.asset, other)))), this.evaluator, this.profiles, CODEC, true
        );
        AssetProfileHistory otherDeclared = AssetProfileHistory.declared(AssetEntity.from("e1", other), "{}", Instant.EPOCH);
        otherDeclared.id = 8L;
        when(this.profiles.findOpen("a2", "e1", ProfileKind.DECLARED)).thenReturn(Optional.of(otherDeclared));
        when(this.evaluator.inferProfile(this.asset)).thenThrow(new WombatEvaluationException("cluster unreachable"));
        when(this.evaluator.inferProfile(other)).thenReturn(Optional.of(CLOUD));

        recorder.record();

        assertEquals("a2", this.opened().assetId);
    }

    private AssetProfileHistory inferred(AssetProfile profile, Long declaredId)
    {
        Encoded encoded = CODEC.encode(profile).orElseThrow();
        AssetProfileHistory source = AssetProfileHistory.declared(AssetEntity.from("e1", this.asset), "{}", Instant.EPOCH);
        source.id = declaredId;
        return AssetProfileHistory.inferred(source, encoded.profileClass(), encoded.profile(), Instant.EPOCH);
    }

    private AssetProfileHistory opened()
    {
        ArgumentCaptor<AssetProfileHistory> captor = ArgumentCaptor.forClass(AssetProfileHistory.class);
        verify(this.profiles).open(captor.capture());
        return captor.getValue();
    }

    private static LLMStaticAsset asset(String id)
    {
        return new LLMStaticAsset(AssetIdentity.of(id, "e1", LLMStaticModule.TYPE), DECLARED);
    }
}
