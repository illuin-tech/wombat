package tech.illuin.wombat.persistence.micrometer;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.step.StepMeterRegistry;
import io.micrometer.core.instrument.step.StepRegistryConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.PowerComponent;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.PowerState;
import tech.illuin.wombat.core.activity.llm.TokenKind;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.persistence.micrometer.data.Aggregation;
import tech.illuin.wombat.persistence.micrometer.data.MetricGroup;
import tech.illuin.wombat.persistence.micrometer.data.TagGroup;
import tech.illuin.wombat.persistence.backend.api.store.MetricSample;
import tech.illuin.wombat.persistence.backend.api.store.MetricStoreContainer;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

public class WombatStepMeterRegistry extends StepMeterRegistry
{
    private final MetricStoreContainer stores;
    private final Clock clock;
    private final long stepMs;
    private long lastPublishedBucketMs;

    private static final Map<String, Aggregation> KUBERNETES_VALUES = Map.of(
        METRIC_K8S_CPU, Aggregation.MEAN,
        METRIC_K8S_RAM, Aggregation.MEAN
    );
    private static final Set<String> KUBERNETES_TAGS = Set.of(
        TAG_ENVIRONMENT,
        TAG_ASSET,
        TAG_ASSET_TYPE,
        TAG_SERVICE,
        TAG_K8S_CLUSTER,
        TAG_K8S_NAMESPACE,
        TAG_K8S_POD,
        TAG_K8S_CONTAINER
    );

    private static final Map<String, Aggregation> KUBERNETES_POWER_VALUES = Map.of(METRIC_K8S_POWER, Aggregation.MEAN);
    /* A container's power parts are told apart by what they cover and their state */
    private static final Set<String> KUBERNETES_POWER_TAGS = union(KUBERNETES_TAGS, Set.of(TAG_POWER_COVERS, TAG_POWER_STATE));

    private static final Map<String, Aggregation> KUBERNETES_SPEND_VALUES = Map.of(METRIC_K8S_SPEND, Aggregation.SUM);
    /* A container's spend is told apart by its currency */
    private static final Set<String> KUBERNETES_SPEND_TAGS = union(KUBERNETES_TAGS, Set.of(TAG_CURRENCY));

    private static final Map<String, Aggregation> LLM_VALUES = Map.of(METRIC_LLM_REQUEST_COUNT, Aggregation.SUM);
    private static final Set<String> LLM_TAGS = Set.of(
        TAG_ENVIRONMENT,
        TAG_ASSET,
        TAG_ASSET_TYPE,
        TAG_SERVICE,
        TAG_LLM_PROVIDER,
        TAG_LLM_MODEL,
        TAG_LLM_LOCATION
    );

    private static final Map<String, Aggregation> LLM_TOKEN_VALUES = Map.of(METRIC_LLM_TOKENS, Aggregation.SUM);
    /* A model's token counts are told apart by their kind */
    private static final Set<String> LLM_TOKEN_TAGS = union(LLM_TAGS, Set.of(TAG_LLM_TOKEN_KIND));

    private static final Map<String, Aggregation> LLM_SPEND_VALUES = Map.of(METRIC_LLM_SPEND, Aggregation.SUM);
    /* A model's spend is told apart by its currency */
    private static final Set<String> LLM_SPEND_TAGS = union(LLM_TAGS, Set.of(TAG_CURRENCY));

    private static final Logger logger = LoggerFactory.getLogger(WombatStepMeterRegistry.class);

    public WombatStepMeterRegistry(
        StepRegistryConfig config,
        Clock clock,
        MetricStoreContainer stores
    ) {
        super(config, clock);
        this.stores = stores;
        this.clock = clock;
        this.stepMs = config.step().toMillis();
        this.lastPublishedBucketMs = Long.MIN_VALUE;
    }

    @Override
    protected TimeUnit getBaseTimeUnit()
    {
        return TimeUnit.MILLISECONDS;
    }

    @Override
    protected void publish()
    {
        long bucketMs = this.closedBucketStart();
        if (bucketMs <= this.lastPublishedBucketMs)
        {
            logger.debug("Window {} was already published, skipping (wallTime={})", bucketMs, this.clock.wallTime());
            return;
        }
        this.lastPublishedBucketMs = bucketMs;
        logger.info("publish() invoked at wallTime={} for window starting at {}", this.clock.wallTime(), bucketMs);

        List<Meter> meters = this.getMeters();
        this.publishKubernetesData(
            bucketMs,
            gather(meters, KUBERNETES_TAGS, KUBERNETES_VALUES),
            power(gather(meters, KUBERNETES_POWER_TAGS, KUBERNETES_POWER_VALUES)),
            spend(gather(meters, KUBERNETES_SPEND_TAGS, KUBERNETES_SPEND_VALUES), METRIC_K8S_SPEND, WombatStepMeterRegistry::containerOf)
        );
        this.publishLLMData(
            bucketMs,
            gather(meters, LLM_TAGS, LLM_VALUES),
            tokens(gather(meters, LLM_TOKEN_TAGS, LLM_TOKEN_VALUES)),
            spend(gather(meters, LLM_SPEND_TAGS, LLM_SPEND_VALUES), METRIC_LLM_SPEND, WombatStepMeterRegistry::modelOf)
        );
    }

    private long closedBucketStart()
    {
        return (this.clock.wallTime() / this.stepMs - 1) * this.stepMs;
    }

    private static Collection<MetricGroup> gather(List<Meter> meters, Set<String> tagKeys, Map<String, Aggregation> valueKeys)
    {
        Map<TagGroup, MetricGroup> groups = new HashMap<>();
        for (Meter meter : meters)
        {
            Meter.Id id = meter.getId();

            TagGroup.from(id, tagKeys).map(
                tags -> groups.computeIfAbsent(tags, MetricGroup::new)
            ).ifPresent(group -> group.recordValues(meter, valueKeys));
        }
        return groups.values();
    }

    private void publishKubernetesData(long ms, Collection<MetricGroup> groups, Map<List<String>, PowerDraw> power, Map<List<String>, Money> spend)
    {
        List<MetricSample<KubernetesData>> samples = new ArrayList<>();
        for (MetricGroup group : groups)
        {
            Optional<Double> cpu = group.value(METRIC_K8S_CPU);
            Optional<Double> ram = group.value(METRIC_K8S_RAM);
            if (cpu.isEmpty() || ram.isEmpty())
            {
                logger.debug("No sample in the last window for container {}, skipping", group.tag(TAG_K8S_POD).orElse("<unknown>"));
                continue;
            }

            KubernetesData data = new KubernetesData(
                group.tag(TAG_SERVICE).orElseThrow(),
                group.tag(TAG_K8S_CLUSTER).orElseThrow(),
                group.tag(TAG_K8S_NAMESPACE).orElseThrow(),
                group.tag(TAG_K8S_POD).orElseThrow(),
                cpu.get(),
                ram.get(),
                power.getOrDefault(containerOf(group), PowerDraw.NONE),
                spend.getOrDefault(containerOf(group), Money.NONE)
            );
            samples.add(MetricSample.of(identityOf(group), ms, this.stepMs, data));
        }

        if (samples.isEmpty())
        {
            logger.info("No CPU/RAM samples in the last window; skipping write");
            return;
        }
        this.stores.save(samples);
        logger.info("Persisted {} container sample(s) at {}", samples.size(), ms);
    }

    private void publishLLMData(long ms, Collection<MetricGroup> groups, Map<List<String>, TokenUsage> tokens, Map<List<String>, Money> spend)
    {
        List<MetricSample<LLMData>> samples = new ArrayList<>();
        for (MetricGroup group : groups)
        {
            Optional<Double> requests = group.value(METRIC_LLM_REQUEST_COUNT);
            TokenUsage modelTokens = tokens.getOrDefault(modelOf(group), TokenUsage.NONE);
            Money modelSpend = spend.getOrDefault(modelOf(group), Money.NONE);
            if (requests.isEmpty() && modelTokens.isEmpty() && modelSpend.isEmpty())
            {
                logger.debug("No sample in the last window for model {}, skipping", group.tag(TAG_LLM_MODEL).orElse("<unknown>"));
                continue;
            }

            LLMData data = new LLMData(
                group.tag(TAG_SERVICE).orElseThrow(),
                group.tag(TAG_LLM_PROVIDER).map(ModelProviderId::of).orElseThrow(),
                group.tag(TAG_LLM_MODEL).map(ModelId::of).orElseThrow(),
                group.tag(TAG_LLM_LOCATION).flatMap(Country::ofCode).orElseThrow(),
                modelTokens,
                requests.map(Double::longValue).orElse(0L),
                modelSpend
            );

            samples.add(MetricSample.of(identityOf(group), ms, this.stepMs, data));
        }

        if (samples.isEmpty())
        {
            logger.info("No LLM samples in the last window; skipping write");
            return;
        }
        this.stores.save(samples);
        logger.info("Persisted {} llm-model sample(s) at {}", samples.size(), ms);
    }

    /**
     * @return the power parts of each container, by {@link #containerOf}
     */
    private static Map<List<String>, PowerDraw> power(Collection<MetricGroup> groups)
    {
        Map<List<String>, PowerDraw> power = new HashMap<>();
        for (MetricGroup group : groups)
        {
            Optional<Double> watts = group.value(METRIC_K8S_POWER);
            if (watts.isEmpty())
                continue;
            Set<PowerComponent> covers = Arrays.stream(group.tag(TAG_POWER_COVERS).orElseThrow().split("\\+"))
                .map(PowerComponent::valueOf)
                .collect(Collectors.toSet());
            PowerDraw.Part part = new PowerDraw.Part(covers, PowerState.valueOf(group.tag(TAG_POWER_STATE).orElseThrow()), watts.get());
            power.merge(containerOf(group), PowerDraw.of(part), PowerDraw::plus);
        }
        return power;
    }

    /**
     * @return the token counts of each model, by {@link #modelOf}
     */
    private static Map<List<String>, TokenUsage> tokens(Collection<MetricGroup> groups)
    {
        Map<List<String>, TokenUsage> tokens = new HashMap<>();
        for (MetricGroup group : groups)
        {
            Optional<Double> count = group.value(METRIC_LLM_TOKENS);
            if (count.isEmpty())
                continue;
            TokenKind kind = TokenKind.valueOf(group.tag(TAG_LLM_TOKEN_KIND).orElseThrow());
            tokens.merge(modelOf(group), TokenUsage.of(kind, count.get().longValue()), TokenUsage::plus);
        }
        return tokens;
    }

    /**
     * @return the spend of each container or model, by {@code key}
     */
    private static Map<List<String>, Money> spend(Collection<MetricGroup> groups, String metric, Function<MetricGroup, List<String>> key)
    {
        Map<List<String>, Money> spend = new HashMap<>();
        for (MetricGroup group : groups)
        {
            Optional<Double> amount = group.value(metric);
            if (amount.isEmpty())
                continue;
            spend.merge(key.apply(group), Money.of(amount.get(), group.tag(TAG_CURRENCY).orElseThrow()), Money::plus);
        }
        return spend;
    }

    /* The LLM tags, which a model's request and token meters share */
    private static List<String> modelOf(MetricGroup group)
    {
        return LLM_TAGS.stream()
            .sorted()
            .map(tag -> group.tag(tag).orElse(""))
            .toList();
    }

    /* The Kubernetes tags, which a container's CPU and power meters share */
    private static List<String> containerOf(MetricGroup group)
    {
        return KUBERNETES_TAGS.stream()
            .sorted()
            .map(tag -> group.tag(tag).orElse(""))
            .toList();
    }

    private static Set<String> union(Set<String> first, Set<String> second)
    {
        Set<String> union = new HashSet<>(first);
        union.addAll(second);
        return Set.copyOf(union);
    }

    private static AssetIdentity identityOf(MetricGroup group)
    {
        return new AssetIdentity(
            group.tag(TAG_ASSET).orElseThrow(),
            group.tag(TAG_ENVIRONMENT).orElseThrow(),
            group.tag(TAG_ASSET_TYPE).orElseThrow()
        );
    }

    public void flush()
    {
        this.publish();
    }
}
