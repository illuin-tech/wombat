package tech.illuin.wombat.telemetry;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;
import io.micrometer.core.instrument.config.MeterFilter;
import io.opentelemetry.instrumentation.micrometer.v1_5.OpenTelemetryMeterRegistry;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.jspecify.annotations.NonNull;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static tech.illuin.wombat.core.source.persistence.micrometer.MicrometerTags.*;

/**
 * Aggregates the sampled metrics ({@code wombat.*}, one meter per sampled container or LLM service) in the OTLP export only: their
 * per-source tags are dropped, so the meters of one environment and namespace merge into one. Without it, a worker sampling a large
 * cluster exceeds the OpenTelemetry SDK's limit of 2000 series per instrument, and the overflowing ones are dropped.
 * The metric store and /q/metrics keep every tag.
 * <p>
 * Set on the OpenTelemetry bridge's registry itself at startup, before any sample: Quarkus does not apply the
 * {@code @MeterFilterConstraint} filters to that registry.
 */
@ApplicationScoped
public class OtlpMeterFilter
{
    /** The tags telling apart the containers, pods and LLM services of an environment */
    static final Set<String> PER_SOURCE_TAGS = Set.of(TAG_ASSET, TAG_SERVICE, TAG_K8S_POD, TAG_K8S_CONTAINER);
    private static final String SAMPLED_PREFIX = "wombat.";

    /* Before MetricsConfig attaches the step registry, which starts the sampling */
    void onStart(@Observes @Priority(1) StartupEvent event, MeterRegistry rootRegistry)
    {
        Set<MeterRegistry> bridges = Collections.newSetFromMap(new IdentityHashMap<>());
        Stream.of(rootRegistry, Metrics.globalRegistry)
            .flatMap(OtlpMeterFilter::registries)
            .filter(OpenTelemetryMeterRegistry.class::isInstance)
            .forEach(bridges::add);
        bridges.forEach(bridge -> bridge.config().meterFilter(aggregateSampledMetrics()));
    }

    private static Stream<MeterRegistry> registries(MeterRegistry registry)
    {
        if (registry instanceof CompositeMeterRegistry composite)
            return Stream.concat(Stream.of(registry), composite.getRegistries().stream().flatMap(OtlpMeterFilter::registries));
        return Stream.of(registry);
    }

    static MeterFilter aggregateSampledMetrics()
    {
        return new MeterFilter() {
            @Override
            public Meter.@NonNull Id map(Meter.@NonNull Id id)
            {
                if (!id.getName().startsWith(SAMPLED_PREFIX))
                    return id;
                List<Tag> kept = id.getTags().stream().filter(tag -> !PER_SOURCE_TAGS.contains(tag.getKey())).toList();
                return id.replaceTags(kept);
            }
        };
    }
}
