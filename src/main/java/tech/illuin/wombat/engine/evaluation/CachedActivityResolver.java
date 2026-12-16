package tech.illuin.wombat.engine.evaluation;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.module.AssetVersions;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluatorProperties.ResolverCacheProperties;

import java.util.Optional;
import java.util.Set;

import static tech.illuin.wombat.commons.ExceptionHelper.uncheck;

public class CachedActivityResolver implements WombatActivityResolver
{
    private final WombatActivityResolver delegate;
    private final AssetVersions versions;
    private final Cache<ActivityCacheKey, Optional<AssetActivity>> cache;

    /**
     * @param versions tells the configuration of the version each range is resolved with, part of the cache key
     */
    public CachedActivityResolver(WombatActivityResolver delegate, AssetVersions versions, ResolverCacheProperties properties)
    {
        this.delegate = delegate;
        this.versions = versions;
        this.cache = Caffeine.newBuilder()
            .maximumSize(properties.maximumSize())
            .expireAfterWrite(properties.expireAfterWrite())
            .build();
    }

    @Override
    public boolean accept(Asset asset)
    {
        return this.delegate.accept(asset);
    }

    @Override @SuppressWarnings("RedundantThrows")
    public Optional<AssetActivity> resolve(AssetIdentity identity, AssetProfile profile, TimeRange range, AssetFilter filter) throws WombatActivityException
    {
        Set<String> serviceIds = filter == null ? Set.of() : filter.filterServiceIds(identity);
        AssetConfiguration configuration = this.versions.at(identity, range).configuration();
        return this.cache.get(
            new ActivityCacheKey(identity, profile, configuration, range, serviceIds),
            uncheck(_ -> this.delegate.resolve(identity, profile, range, filter))
        );
    }

    /**
     * @param profile       the profile the asset declared over {@code range}
     * @param configuration the configuration the asset had over {@code range}: the asset's activity over a range is
     *                      resolved anew once its history tells another version for it
     */
    public record ActivityCacheKey(AssetIdentity identity, AssetProfile profile, AssetConfiguration configuration, TimeRange range, Set<String> serviceIds) {}
}
