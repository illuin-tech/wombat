package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.profile.RecordedProfilePeriod;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIAsset;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIConfiguration;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIProfile;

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

class RecordedVersionHistoryTest
{
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new LLMStaticModule(), new LLMVertexAIModule()));
    private static final AssetDefinitions DEFINITIONS = new AssetDefinitions(MAPPER);
    private static final AssetIdentity IDENTITY = AssetIdentity.of("a1", "e1", LLMStaticModule.TYPE);
    private static final AssetIdentity VERTEX = AssetIdentity.of("a1", "e1", LLMVertexAIModule.TYPE);
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static final LLMStaticProfile SMALL = profile("small");
    private static final LLMStaticProfile LARGE = profile("large");
    private static final LLMStaticProfile CURRENT = profile("current");

    private AssetProfileHistoryRepository profiles;
    private RecordedVersionHistory history;
    private List<AssetProfileHistory> declared;
    private List<AssetConfigurationHistory> configured;
    private final List<AssetProfileHistory> inferred = new ArrayList<>();

    @BeforeEach
    void setUp()
    {
        this.profiles = mock(AssetProfileHistoryRepository.class);
        AssetConfigurationHistoryRepository configurations = mock(AssetConfigurationHistoryRepository.class);
        this.history = new RecordedVersionHistory(this.profiles, configurations, DEFINITIONS);
        this.declared = new ArrayList<>();
        this.configured = new ArrayList<>();
        when(this.profiles.findOverlapping(any(), any(), any(), any())).thenAnswer(invocation -> List.copyOf(this.declared));
        when(configurations.findOverlapping(any(), any(), any(), any())).thenAnswer(invocation -> List.copyOf(this.configured));
        when(this.profiles.findInferred(any(), any(), any())).thenAnswer(invocation -> {
            Collection<Long> sources = invocation.getArgument(0);
            return this.inferred.stream().filter(period -> sources.contains(period.declaredId)).toList();
        });
    }

    @Test
    void eachProfilePeriodIsAVersion()
    {
        this.declared(asset(SMALL), T0, T0.plus(Duration.ofHours(2)));
        this.declared(asset(LARGE), T0.plus(Duration.ofHours(2)), null);

        List<AssetVersion> versions = this.history.versions(asset(CURRENT), hours(1, 4));

        assertEquals(List.of(
            AssetVersion.of(TimeRange.between(T0, T0.plus(Duration.ofHours(2))), SMALL, AssetConfiguration.NONE),
            AssetVersion.of(TimeRange.between(T0.plus(Duration.ofHours(2)), Instant.MAX), LARGE, AssetConfiguration.NONE)
        ), versions);
        verify(this.profiles).findOverlapping("a1", "e1", T0.plus(Duration.ofHours(1)), T0.plus(Duration.ofHours(4)));
    }

    @Test
    void aVersionStartsWithEachChangeOfProfileOrOfConfiguration()
    {
        /* Profile changed at 02:00, configuration at 01:00 and 03:00 */
        this.declared(vertex("projects/x", 500), T0, T0.plus(Duration.ofHours(2)));
        this.declared(vertex("projects/x", 800), T0.plus(Duration.ofHours(2)), null);
        this.configured(vertex("projects/a", 500), T0, T0.plus(Duration.ofHours(1)));
        this.configured(vertex("projects/b", 500), T0.plus(Duration.ofHours(1)), T0.plus(Duration.ofHours(3)));
        this.configured(vertex("projects/c", 500), T0.plus(Duration.ofHours(3)), null);

        List<AssetVersion> versions = this.history.versions(vertex("projects/now", 100), hours(0, 4));

        assertEquals(List.of(
            "0 500 projects/a", "1 500 projects/b", "2 800 projects/b", "3 800 projects/c"
        ), versions.stream().map(RecordedVersionHistoryTest::describe).toList());
    }

    @Test
    void anAssetWithoutConfigurationHistoryHasItsCurrentConfiguration()
    {
        this.declared(vertex("projects/x", 500), T0, null);

        AssetVersion version = this.history.versions(vertex("projects/now", 100), hours(0, 4)).getFirst();

        assertEquals(new LLMVertexAIConfiguration("projects/now"), version.configuration());
        assertEquals(500, ((LLMVertexAIProfile) version.profile()).outputTokensPerRequest());
    }

    @Test
    void aProfileRecordedForAnotherTypeOfAssetIsTheCurrentOne()
    {
        AssetProfileHistory period = this.declared(asset(SMALL), T0, null);
        period.assetType = "acme.other";

        assertEquals(List.of(AssetVersion.of(TimeRange.between(T0, Instant.MAX), CURRENT, AssetConfiguration.NONE)), this.history.versions(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void aProfileThatCannotBeReadIsTheAssetAsItIsNow()
    {
        AssetProfileHistory period = this.declared(asset(SMALL), T0, null);
        period.profile = "{\"models\": \"not a list\"";

        assertEquals(List.of(AssetVersion.of(TimeRange.between(T0, Instant.MAX), CURRENT, AssetConfiguration.NONE)), this.history.versions(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void anEmptyPeriodIsLeftOut()
    {
        this.declared(asset(SMALL), T0, T0);
        this.declared(asset(LARGE), T0, null);

        assertEquals(List.of(AssetVersion.of(TimeRange.between(T0, Instant.MAX), LARGE, AssetConfiguration.NONE)), this.history.versions(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void inferred_handsBackAsRecordedTheProfilesInferredFromTheVersionsDeclaredProfile()
    {
        AssetProfileHistory small = this.declared(asset(SMALL), T0, T0.plus(Duration.ofHours(2)));
        AssetProfileHistory large = this.declared(asset(LARGE), T0.plus(Duration.ofHours(2)), null);
        this.inferredFrom(small, new RecordedProfile("acme.v1", "from-small"), T0, T0.plus(Duration.ofHours(2)));
        this.inferredFrom(large, new RecordedProfile("acme.v1", "first"), T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(3)));
        this.inferredFrom(large, new RecordedProfile("acme.v2", "second"), T0.plus(Duration.ofHours(3)), null);

        List<RecordedProfilePeriod> periods = this.history.inferred(asset(CURRENT), AssetVersion.of(hours(2, 4), LARGE, AssetConfiguration.NONE));

        assertEquals(List.of(
            RecordedProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(2)), T0.plus(Duration.ofHours(3))), new RecordedProfile("acme.v1", "first")),
            RecordedProfilePeriod.of(TimeRange.between(T0.plus(Duration.ofHours(3)), Instant.MAX), new RecordedProfile("acme.v2", "second"))
        ), periods);
    }

    @Test
    void inferred_tellsNothing_whenNoDeclaredPeriodHasTheVersionsProfile()
    {
        AssetProfileHistory small = this.declared(asset(SMALL), T0, null);
        this.inferredFrom(small, new RecordedProfile("acme.v1", "from-small"), T0, null);

        assertEquals(List.of(), this.history.inferred(asset(CURRENT), AssetVersion.of(hours(0, 4), LARGE, AssetConfiguration.NONE)));
    }

    private void inferredFrom(AssetProfileHistory declared, RecordedProfile recorded, Instant from, Instant to)
    {
        AssetProfileHistory period = AssetProfileHistory.inferred(declared, recorded, from);
        period.id = 100L + this.inferred.size();
        period.validTo = to;
        this.inferred.add(period);
    }

    @Test
    void anAssetWithNoHistoryHasNone()
    {
        assertEquals(List.of(), this.history.versions(asset(CURRENT), hours(0, 4)));
    }

    @Test
    void anUnboundedRangeIsReadOverTheSpanTheDatabaseStores()
    {
        this.history.versions(asset(CURRENT), TimeRange.between(Instant.MIN, Instant.MAX));

        verify(this.profiles).findOverlapping("a1", "e1", Instant.EPOCH, Instant.parse("9999-12-31T23:59:59Z"));
    }

    @Test
    void aRangeOutsideThatSpanReadsNothing()
    {
        assertEquals(List.of(), this.history.versions(asset(CURRENT), TimeRange.between(Instant.MIN, Instant.EPOCH.minusSeconds(1))));
        verify(this.profiles, never()).findOverlapping(any(), any(), any(), any());
    }

    private static String describe(AssetVersion version)
    {
        long hour = Duration.between(T0, version.range().start()).toHours();
        int tokens = ((LLMVertexAIProfile) version.profile()).outputTokensPerRequest();
        return hour + " " + tokens + " " + ((LLMVertexAIConfiguration) version.configuration()).resourceName();
    }

    /* Written as the recorder writes them: the parts of the asset's definition */
    private AssetProfileHistory declared(Asset asset, Instant from, Instant to)
    {
        AssetProfileHistory period = AssetProfileHistory.of(AssetEntity.from("e1", asset), DEFINITIONS.split(asset).profile(), from);
        period.id = (long) this.declared.size() + 1;
        period.validTo = to;
        this.declared.add(period);
        return period;
    }

    private void configured(Asset asset, Instant from, Instant to)
    {
        AssetConfigurationHistory period = AssetConfigurationHistory.of(AssetEntity.from("e1", asset), DEFINITIONS.split(asset).configuration(), from);
        period.id = (long) this.configured.size() + 1;
        period.validTo = to;
        this.configured.add(period);
    }

    private static LLMStaticAsset asset(LLMStaticProfile profile)
    {
        return new LLMStaticAsset(IDENTITY, profile);
    }

    private static LLMVertexAIAsset vertex(String resourceName, int outputTokensPerRequest)
    {
        return new LLMVertexAIAsset(VERTEX, "https://monitoring.googleapis.com", resourceName, null, new LLMVertexAIProfile(outputTokensPerRequest, List.of("gemini-2.5-flash")));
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
