package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class RecordedProfileHistoryTest
{
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new LLMStaticModule()));
    private static final InferredProfileCodec CODEC = new InferredProfileCodec(List.of(new LLMStaticModule()));
    private static final AssetIdentity IDENTITY = AssetIdentity.of("a1", "e1", LLMStaticModule.TYPE);
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final LLMStaticProfile SMALL = profile("small");
    private static final LLMStaticProfile LARGE = profile("large");
    private static final LLMStaticProfile CURRENT = profile("current");

    private AssetProfileHistoryRepository repository;
    private RecordedProfileHistory history;
    private List<AssetProfileHistory> periods;
    private List<AssetProfileHistory> inferred;

    @BeforeEach
    void setUp()
    {
        this.repository = mock(AssetProfileHistoryRepository.class);
        this.history = new RecordedProfileHistory(this.repository, MAPPER, CODEC);
        this.periods = new ArrayList<>();
        this.inferred = new ArrayList<>();
        when(this.repository.findOverlapping(any(), any(), any(), any(), any())).thenAnswer(invocation -> List.copyOf(this.periods));
        when(this.repository.findInferred(any(), any(), any())).thenAnswer(invocation -> {
            Collection<Long> declared = invocation.getArgument(0);
            return this.inferred.stream().filter(period -> declared.contains(period.declaredId)).toList();
        });
    }

    @Test
    void eachPeriodDeclaresTheProfileItRecorded()
    {
        this.period(SMALL, T0, T0.plus(Duration.ofHours(2)));
        this.period(LARGE, T0.plus(Duration.ofHours(2)), null);

        List<ProfilePeriod> periods = this.history.periods(asset(CURRENT), hours(1, 4));

        assertEquals(List.of(
            ProfilePeriod.of(TimeRange.between(T0, T0.plus(Duration.ofHours(2))), SMALL),
            ProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), LARGE)
        ), periods);
        verify(this.repository).findOverlapping("a1", "e1", ProfileKind.DECLARED, T0.plus(Duration.ofHours(1)), T0.plus(Duration.ofHours(4)));
    }

    @Test
    void aProfileRecordedForAnotherTypeOfAssetDeclaresTheCurrentProfile()
    {
        AssetProfileHistory period = this.period(SMALL, T0, null);
        period.assetType = "acme.other";

        assertEquals(List.of(ProfilePeriod.of(TimeRange.between(T0, Instant.MAX), CURRENT)), this.history.periods(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void aProfileThatCannotBeReadDeclaresTheCurrentProfile()
    {
        AssetProfileHistory period = this.period(SMALL, T0, null);
        period.profile = "{\"models\": \"not a list\"";

        assertEquals(List.of(ProfilePeriod.of(TimeRange.between(T0, Instant.MAX), CURRENT)), this.history.periods(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void anEmptyPeriodIsLeftOut()
    {
        this.period(SMALL, T0, T0);
        this.period(LARGE, T0, null);

        assertEquals(List.of(ProfilePeriod.of(TimeRange.between(T0, Instant.MAX), LARGE)), this.history.periods(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void anAssetWithNoRecordedPeriodHasNoHistory()
    {
        assertEquals(List.of(), this.history.periods(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void anUnboundedRangeIsReadOverTheSpanTheDatabaseStores()
    {
        this.history.periods(asset(CURRENT), TimeRange.between(Instant.MIN, Instant.MAX));

        verify(this.repository).findOverlapping("a1", "e1", ProfileKind.DECLARED, Instant.EPOCH, Instant.parse("9999-12-31T23:59:59Z"));
    }

    @Test
    void aRangeOutsideThatSpanReadsNothing()
    {
        assertEquals(List.of(), this.history.periods(asset(CURRENT), TimeRange.between(Instant.MIN, Instant.EPOCH.minusSeconds(1))));
        verify(this.repository, never()).findOverlapping(any(), any(), any(), any(), any());
    }

    @Test
    void inferred_tellsTheProfilesInferredFromTheDeclaredPeriodsWithTheDeclaredProfile()
    {
        AssetProfileHistory small = this.period(SMALL, T0, T0.plus(Duration.ofHours(2)));
        AssetProfileHistory large = this.period(LARGE, T0.plus(Duration.ofHours(2)), null);
        this.inferredFrom(small, InferredProfileCodecTest.BARE, T0.plus(Duration.ofMinutes(10)), T0.plus(Duration.ofHours(2)));
        this.inferredFrom(large, InferredProfileCodecTest.BARE, T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(3)));
        this.inferredFrom(large, InferredProfileCodecTest.CLOUD, T0.plus(Duration.ofHours(3)), null);

        List<ProfilePeriod> periods = this.history.inferred(asset(CURRENT), ProfilePeriod.of(hours(2, 4), LARGE));

        assertEquals(List.of(
            ProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(3))), InferredProfileCodecTest.BARE),
            ProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(3)), Instant.MAX), InferredProfileCodecTest.CLOUD)
        ), periods);
    }

    @Test
    void inferred_tellsNothingWhenNoDeclaredPeriodHasTheDeclaredProfile()
    {
        AssetProfileHistory small = this.period(SMALL, T0, null);
        this.inferredFrom(small, InferredProfileCodecTest.CLOUD, T0, null);

        assertEquals(List.of(), this.history.inferred(asset(CURRENT), ProfilePeriod.of(hours(0, 4), LARGE)));
        verify(this.repository, never()).findInferred(any(), any(), any());
    }

    @Test
    void inferred_tellsNothingWhenOneOfTheProfilesCannotBeReadBack()
    {
        AssetProfileHistory small = this.period(SMALL, T0, null);
        this.inferredFrom(small, InferredProfileCodecTest.BARE, T0, T0.plus(Duration.ofHours(1)));
        this.inferredFrom(small, InferredProfileCodecTest.CLOUD, T0.plus(Duration.ofHours(1)), null).profileClass = "acme.RemovedProfile";

        assertEquals(List.of(), this.history.inferred(asset(CURRENT), ProfilePeriod.of(hours(0, 4), SMALL)));
    }

    private AssetProfileHistory inferredFrom(AssetProfileHistory declared, AssetProfile profile, Instant from, Instant to)
    {
        InferredProfileCodec.Encoded encoded = CODEC.encode(profile).orElseThrow();
        AssetProfileHistory period = AssetProfileHistory.inferred(declared, encoded.profileClass(), encoded.profile(), from);
        period.id = 100L + this.inferred.size();
        period.validTo = to;
        this.inferred.add(period);
        return period;
    }

    /* Written as the recorder writes them: the profile as in the asset's definition */
    private AssetProfileHistory period(LLMStaticProfile profile, Instant from, Instant to)
    {
        AssetProfileHistory period = AssetProfileHistory.declared(AssetEntity.from("e1", asset(profile)), MAPPER.valueToTree(asset(profile)).get("profile").toString(), from);
        period.id = (long) this.periods.size() + 1;
        period.validTo = to;
        this.periods.add(period);
        return period;
    }

    private static LLMStaticAsset asset(LLMStaticProfile profile)
    {
        return new LLMStaticAsset(IDENTITY, profile);
    }

    private static LLMStaticProfile profile(String model)
    {
        return new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of(model), FRANCE, 1000, 500, List.of(new ConstantScenario()));
    }

    private static TimeRange hours(int from, int to)
    {
        return new TimeRange(T0.plus(Duration.ofHours(from)), T0.plus(Duration.ofHours(to)), Duration.ofHours(1));
    }
}
