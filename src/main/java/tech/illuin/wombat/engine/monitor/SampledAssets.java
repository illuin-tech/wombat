package tech.illuin.wombat.engine.monitor;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.source.data.MetricData;
import tech.illuin.wombat.core.source.persistence.WombatMetricPersister;
import tech.illuin.wombat.core.source.persistence.WombatPersistenceException;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * When each asset was last sampled: its source ran and its metrics were persisted. A source that fails is only logged by
 * the core's {@code AssetMonitor}, so an asset whose last sample gets old is one failing to be sampled: a worker tells
 * its aggregator, see {@code WorkerInfo.Sampling}. Held in memory, it starts empty.
 */
@ApplicationScoped
public class SampledAssets
{
    private final Map<AssetIdentity, Sample> samples = new ConcurrentHashMap<>();
    private final Clock clock;

    @Inject
    public SampledAssets()
    {
        this(Clock.systemUTC());
    }

    public SampledAssets(Clock clock)
    {
        this.clock = clock;
    }

    public void sampled(AssetIdentity identity, int metrics)
    {
        this.samples.put(identity, new Sample(this.clock.instant(), metrics));
    }

    public Optional<Sample> last(AssetIdentity identity)
    {
        return Optional.ofNullable(this.samples.get(identity));
    }

    /** Persists through {@code delegate}, and records the asset as sampled once it did. */
    public WombatMetricPersister tracking(WombatMetricPersister delegate)
    {
        return new Tracking(delegate, this);
    }

    /**
     * @param at      when its metrics were persisted
     * @param metrics how many, none when e.g. a cluster runs no pod
     */
    public record Sample(Instant at, int metrics) {}

    private record Tracking(WombatMetricPersister delegate, SampledAssets sampled) implements WombatMetricPersister
    {
        @Override
        public void persist(AssetIdentity identity, AssetType type, Collection<MetricData> metrics) throws WombatPersistenceException
        {
            this.delegate.persist(identity, type, metrics);
            this.sampled.sampled(identity, metrics.size());
        }
    }
}
