package tech.illuin.wombat.telemetry;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.sdk.resources.Resource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.commons.WombatProperties;

/**
 * Identifies this node in the telemetry it exports over OTLP (see doc/telemetry.md): Quarkus merges every {@link Resource}
 * bean into the resource of the metrics and logs, so a backend fed by several nodes (an aggregator and its workers) can
 * tell them apart.
 */
@ApplicationScoped
public class TelemetryResource
{
    /** The node's {@code wombat.mode}: standalone, aggregator or worker. */
    public static final AttributeKey<String> MODE = AttributeKey.stringKey("wombat.mode");
    /** The worker's {@code wombat.worker.id}, on workers only. */
    public static final AttributeKey<String> WORKER_ID = AttributeKey.stringKey("wombat.worker.id");

    @Produces
    @Singleton
    Resource wombatResource(WombatProperties properties)
    {
        AttributesBuilder attributes = Attributes.builder().put(MODE, properties.mode().name());
        if (properties.mode() == NodeMode.worker)
        {
            properties.worker().id().ifPresent(id -> attributes.put(WORKER_ID, id));
        }
        return Resource.create(attributes.build());
    }
}
