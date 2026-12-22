package tech.illuin.wombat.persistence;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Singleton;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.core.source.persistence.micrometer.MicrometerMetricPersister;
import tech.illuin.wombat.engine.monitor.SampledAssets;
import tech.illuin.wombat.persistence.dialect.JsonPathDialect;

@ApplicationScoped
public class PersistenceConfig
{
    /** Tracked, so that a worker tells its aggregator the assets which fail to be sampled. */
    @Singleton
    public WombatMetricPersister provideMicrometerMetricPersister(MeterRegistry meterRegistry, SampledAssets sampled)
    {
        return sampled.tracking(new MicrometerMetricPersister(meterRegistry));
    }

    @Singleton
    public JsonPathDialect provideJsonPathDialect(PersistenceBackendProperties backendProps)
    {
        return switch (backendProps.mode())
        {
            case sqlite -> JsonPathDialect.SQLITE;
            case postgresql -> JsonPathDialect.POSTGRESQL;
        };
    }
}
