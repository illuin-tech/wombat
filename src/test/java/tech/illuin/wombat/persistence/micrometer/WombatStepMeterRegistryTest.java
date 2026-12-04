package tech.illuin.wombat.persistence.micrometer;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.step.StepRegistryConfig;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.activity.llm.TokenKind;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.persistence.WombatPersistenceException;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.KubernetesMapper;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.LLMMapper;
import tech.illuin.wombat.core.source.persistence.micrometer.mapped.MappedMicrometerMetricPersister;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.persistence.backend.api.store.MetricSample;
import tech.illuin.wombat.persistence.backend.api.store.MetricStore;
import tech.illuin.wombat.persistence.backend.api.store.MetricStoreContainer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

/**
 * Covers what a persisted row means: the instant it is stamped with, the window length it stands
 * for, and how the samples taken during that window collapse into its value.
 */
class WombatStepMeterRegistryTest
{
    private static final long HOUR_MS = 3_600_000L;

    private MockClock clock;
    private MetricStore<KubernetesData> kubernetesStore;
    private MetricStore<LLMData> llmStore;
    private WombatStepMeterRegistry registry;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp()
    {
        this.clock = new MockClock();
        this.kubernetesStore = mock(MetricStore.class);
        this.llmStore = mock(MetricStore.class);
        this.registry = new WombatStepMeterRegistry(hourlyConfig(), this.clock, new MetricStoreContainer(Map.of(ServiceFamily.KUBERNETES_CONTAINER, this.kubernetesStore, ServiceFamily.LLM, this.llmStore)));
    }

    @AfterEach
    void tearDown()
    {
        this.registry.close();
    }

    @Test
    void publish_averagesTheCpuSamplesOfTheWindow()
    {
        this.recordCpu(100.0);
        this.recordCpu(300.0);
        this.recordRam(2048.0);

        this.closeWindow();

        MetricSample<KubernetesData> row = this.captureKubernetesRow();
        assertEquals(200.0, row.data().cpuNanocores(), 1e-9);
        assertEquals(2048.0, row.data().ramBytes(), 1e-9);
    }

    /* Through the core's persister, so that the tags it writes are the ones read back */
    @Test
    void publish_averagesThePowerPartsOfTheWindow() throws WombatPersistenceException
    {
        MappedMicrometerMetricPersister persister = new MappedMicrometerMetricPersister(this.registry, new KubernetesMapper());
        AssetType type = AssetType.of("tech.illuin", "wombat-module", "kepler", ActivityRegime.MEASURED, ServiceFamily.KUBERNETES_CONTAINER);
        AssetIdentity identity = AssetIdentity.of("asset", "env", type);
        persister.persist(identity, type, List.of(new KubernetesData("api", "asset", "shop", "pod", 100.0, 0.0, PowerDraw.of(
            PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 10.0),
            PowerDraw.Part.of(PowerComponent.CPU, PowerState.IDLE_ONLY, 4.0)
        ), Money.NONE)));
        persister.persist(identity, type, List.of(new KubernetesData("api", "asset", "shop", "pod", 300.0, 0.0, PowerDraw.of(
            PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 20.0),
            PowerDraw.Part.of(PowerComponent.CPU, PowerState.IDLE_ONLY, 8.0)
        ), Money.NONE)));

        this.closeWindow();

        KubernetesData data = this.captureKubernetesRow().data();
        assertEquals(200.0, data.cpuNanocores(), 1e-9);
        assertEquals(Set.of(PowerDraw.Part.of(PowerComponent.CPU, PowerState.ACTIVE_ONLY, 15.0), PowerDraw.Part.of(PowerComponent.CPU, PowerState.IDLE_ONLY, 6.0)), Set.copyOf(data.power().parts()));
    }

    @Test
    void publish_writesNoPowerForContainersMeasuringNone()
    {
        this.recordCpu(100.0);
        this.recordRam(2048.0);

        this.closeWindow();

        assertEquals(PowerDraw.NONE, this.captureKubernetesRow().data().power());
    }

    /* Through the core's persister, as the power: each sample is what was spent since the previous one */
    @Test
    void publish_sumsTheSpendOfTheWindow_perCurrency() throws WombatPersistenceException
    {
        MappedMicrometerMetricPersister persister = new MappedMicrometerMetricPersister(this.registry, new LLMMapper());
        AssetType type = AssetType.of("tech.illuin", "wombat-module", "llm-openrouter", ActivityRegime.MEASURED, ServiceFamily.LLM);
        AssetIdentity identity = AssetIdentity.of("asset", "env", type);
        persister.persist(identity, type, List.of(spent(Money.of(0.5, "USD"))));
        persister.persist(identity, type, List.of(spent(Money.of(0.25, "USD").plus(Money.of(1.0, "EUR")))));

        this.closeWindow();

        assertEquals(Money.of(0.75, "USD").plus(Money.of(1.0, "EUR")), this.captureLLMRow().data().spend());
    }

    /** Each sample is the tokens produced since the previous one, so the window holds their total. */
    @Test
    void publish_sumsTheOutputTokensOfTheWindow()
    {
        this.recordTokens(120.0);
        this.recordTokens(80.0);

        this.closeWindow();

        assertEquals(200L, this.captureLLMRow().data().tokens().by(OUTPUT).orElseThrow());
    }

    /** Each sample carries the requests it covers, so the window holds their total. */
    @Test
    void publish_sumsTheRequestsOfTheWindow()
    {
        this.recordTokens(120.0);
        this.recordRequests(1.0);
        this.recordTokens(80.0);
        this.recordRequests(3.0);

        this.closeWindow();

        assertEquals(4L, this.captureLLMRow().data().requests());
    }

    /**
     * The identity columns are filled from tags, which is the only path it has through the aggregation window: the
     * samples themselves are gone by publish time, only their grouped tags remain.
     */
    @Test
    void publish_fillsTheIdentityColumnsFromTheGroupedTags()
    {
        this.recordCpu(100.0);
        this.recordRam(1.0);
        this.recordTokens(10.0);

        this.closeWindow();

        MetricSample<KubernetesData> kubernetesRow = this.captureKubernetesRow();
        assertEquals("asset", kubernetesRow.asset().id());
        assertEquals("env", kubernetesRow.asset().environmentId());
        assertEquals("tech.illuin.wombat-module.kubernetes-api", kubernetesRow.asset().assetType());

        MetricSample<LLMData> llmRow = this.captureLLMRow();
        assertEquals("asset", llmRow.asset().id());
        assertEquals("env", llmRow.asset().environmentId());
        assertEquals("tech.illuin.wombat-module.llm-prometheus", llmRow.asset().assetType());
    }

    @Test
    void publish_stampsTheRowWithTheStartOfTheWindowItSummarises()
    {
        this.recordCpu(100.0);
        this.recordRam(1.0);

        this.closeWindow();

        MetricSample<KubernetesData> row = this.captureKubernetesRow();
        assertEquals(0L, row.instantMs());
        assertEquals(HOUR_MS, row.windowMs());
    }

    /**
     * Micrometer schedules the publish at a random offset of up to 80% of the step past the window
     * boundary, so the clock at publish time says nothing about which window the samples belong to.
     */
    @Test
    void publish_ignoresHowLateInTheNextWindowItRuns()
    {
        this.closeWindow();

        this.recordCpu(500.0);
        this.recordRam(1.0);
        this.clock.add(Duration.ofHours(1).plusMinutes(47));
        this.registry.flush();

        MetricSample<KubernetesData> row = this.captureKubernetesRow();
        assertEquals(HOUR_MS, row.instantMs());
        assertEquals(500.0, row.data().cpuNanocores(), 1e-9);
    }

    /**
     * On shutdown micrometer flushes the window that closed and then, after rolling the meters over,
     * the partial one in progress — which belongs to a window the next start writes itself.
     */
    @Test
    void publish_writesAWindowOnlyOnce()
    {
        this.recordCpu(100.0);
        this.recordRam(1.0);

        this.closeWindow();
        this.registry.flush();
        this.clock.add(Duration.ofMinutes(30));
        this.registry.flush();

        verify(this.kubernetesStore, times(1)).save(any());
    }

    @Test
    void publish_writesNothingForAWindowWithoutSamples()
    {
        this.closeWindow();

        verify(this.kubernetesStore, never()).save(any());
        verify(this.llmStore, never()).save(any());
    }

    /** Lets the window holding the recorded samples close, then drains it. */
    private void closeWindow()
    {
        this.clock.add(Duration.ofHours(1));
        this.registry.flush();
    }

    private MetricSample<KubernetesData> captureKubernetesRow()
    {
        return captureSingle(this.kubernetesStore);
    }

    private static LLMData spent(Money spend)
    {
        return new LLMData("chat", ModelProviderId.of("mistralai"), ModelId.of("mistral-large-latest"), Country.FRANCE, TokenUsage.of(OUTPUT, 10L), 1L, spend);
    }

    private MetricSample<LLMData> captureLLMRow()
    {
        return captureSingle(this.llmStore);
    }

    @SuppressWarnings("unchecked")
    private static <T extends MetricData> MetricSample<T> captureSingle(MetricStore<T> store)
    {
        ArgumentCaptor<Collection<MetricSample<T>>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(store).save(captor.capture());
        assertEquals(1, captor.getValue().size());
        return captor.getValue().iterator().next();
    }

    private void recordCpu(double nanocores)
    {
        this.summary(METRIC_K8S_CPU, kubernetesTags()).record(nanocores);
    }

    private void recordRam(double bytes)
    {
        this.summary(METRIC_K8S_RAM, kubernetesTags()).record(bytes);
    }

    private void recordTokens(double tokens)
    {
        this.summary(METRIC_LLM_TOKENS, tokenTags(OUTPUT)).record(tokens);
    }

    private void recordRequests(double requests)
    {
        this.summary(METRIC_LLM_REQUEST_COUNT, llmTags()).record(requests);
    }

    private DistributionSummary summary(String name, List<Tag> tags)
    {
        return DistributionSummary.builder(name).tags(tags).register(this.registry);
    }

    private static List<Tag> kubernetesTags()
    {
        return List.of(
            Tag.of(TAG_ENVIRONMENT, "env"),
            Tag.of(TAG_ASSET, "asset"),
            Tag.of(TAG_ASSET_TYPE, "tech.illuin.wombat-module.kubernetes-api"),
            Tag.of(TAG_SERVICE, "api"),
            Tag.of(TAG_K8S_CLUSTER, "cluster"),
            Tag.of(TAG_K8S_NAMESPACE, "namespace"),
            Tag.of(TAG_K8S_POD, "pod"),
            Tag.of(TAG_K8S_CONTAINER, "api")
        );
    }

    private static List<Tag> llmTags()
    {
        return List.of(
            Tag.of(TAG_ENVIRONMENT, "env"),
            Tag.of(TAG_ASSET, "asset"),
            Tag.of(TAG_ASSET_TYPE, "tech.illuin.wombat-module.llm-prometheus"),
            Tag.of(TAG_SERVICE, "mistral-large-latest"),
            Tag.of(TAG_LLM_PROVIDER, "mistralai"),
            Tag.of(TAG_LLM_MODEL, "mistral-large-latest"),
            Tag.of(TAG_LLM_LOCATION, "FRA")
        );
    }

    private static List<Tag> tokenTags(TokenKind kind)
    {
        List<Tag> tags = new ArrayList<>(llmTags());
        tags.add(Tag.of(TAG_LLM_TOKEN_KIND, kind.name()));
        return tags;
    }

    /** Disabled so the registry never schedules a publish of its own: every test drains it by hand. */
    private static StepRegistryConfig hourlyConfig()
    {
        return new StepRegistryConfig()
        {
            @Override
            public String prefix()
            {
                return "wombat";
            }

            @Override
            public Duration step()
            {
                return Duration.ofHours(1);
            }

            @Override
            public boolean enabled()
            {
                return false;
            }

            @Override
            public String get(@NonNull String key)
            {
                return null;
            }
        };
    }
}
