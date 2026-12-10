package tech.illuin.wombat.engine.evaluation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.module.AssetVersions;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.activity.WombatActivityException;
import tech.illuin.wombat.core.activity.WombatActivityResolver;
import tech.illuin.wombat.core.activity.commons.AssetActivity;
import tech.illuin.wombat.core.activity.commons.AssetFilter;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.engine.evaluation.CachedAssetEvaluatorProperties.ResolverCacheProperties;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CachedActivityResolverTest
{
    private WombatActivityResolver delegate;
    private CachedActivityResolver resolver;

    private TimeRange timeRange;
    private AssetIdentity asset;
    private AssetProfile profile;
    /* The configuration the versions tell for any range */
    private AssetConfiguration configuration = AssetConfiguration.NONE;
    private Optional<AssetActivity> activity;

    @BeforeEach
    void setUp()
    {
        this.delegate = mock(WombatActivityResolver.class);
        AssetVersions versions = new AssetVersions()
        {
            @Override
            public AssetType type(AssetIdentity identity)
            {
                throw new UnsupportedOperationException();
            }

            @Override
            public AssetVersion at(AssetIdentity identity, TimeRange range)
            {
                return AssetVersion.of(range, null, CachedActivityResolverTest.this.configuration);
            }
        };
        this.resolver = new CachedActivityResolver(this.delegate, versions, new TestCacheProperties());

        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        this.timeRange = new TimeRange(start, start.plus(Duration.ofDays(1)), Duration.ofHours(1));

        AssetIdentity identity = new AssetIdentity("anthropic.org", "env1", "tech.illuin.wombat-module.llm-anthropic");
        this.asset = identity;
        this.profile = mock(AssetProfile.class);

        this.activity = Optional.of(new AssetActivity(identity, List.of()));
    }

    @Test
    void identicalRequestsInvokeDelegateOnce() throws WombatActivityException
    {
        AssetFilter filter = AssetFilter.none();
        when(this.delegate.resolve(this.asset, this.profile, this.timeRange, filter)).thenReturn(this.activity);

        assertSame(this.activity, this.resolver.resolve(this.asset, this.profile, this.timeRange, filter));
        assertSame(this.activity, this.resolver.resolve(this.asset, this.profile, this.timeRange, filter));
        verify(this.delegate, times(1)).resolve(this.asset, this.profile, this.timeRange, filter);
    }

    @Test
    void filtersScopingOtherAssetsShareTheSameEntry() throws WombatActivityException
    {
        AssetFilter otherEnvironment = AssetFilter.of("env2", List.of("other"));
        when(this.delegate.resolve(any(), any(), any(), any())).thenReturn(this.activity);

        this.resolver.resolve(this.asset, this.profile, this.timeRange, AssetFilter.none());
        this.resolver.resolve(this.asset, this.profile, this.timeRange, otherEnvironment);
        this.resolver.resolve(this.asset, this.profile, this.timeRange, null);

        verify(this.delegate, times(1)).resolve(any(), any(), any(), any());
    }

    @Test
    void differingServiceIdsOrRangesMissTheCache() throws WombatActivityException
    {
        AssetFilter modelFilter = new AssetFilter(Set.of(new AssetFilter.Environment("env1", Set.of(new AssetFilter.Asset("anthropic.org", Set.of("claude-opus-5-5"))))));
        TimeRange otherRange = new TimeRange(this.timeRange.start(), this.timeRange.end(), Duration.ofDays(1));
        when(this.delegate.resolve(any(), any(), any(), any())).thenReturn(this.activity);

        this.resolver.resolve(this.asset, this.profile, this.timeRange, AssetFilter.none());
        this.resolver.resolve(this.asset, this.profile, this.timeRange, modelFilter);
        this.resolver.resolve(this.asset, this.profile, otherRange, AssetFilter.none());

        verify(this.delegate, times(3)).resolve(any(), any(), any(), any());
    }

    @Test
    void differingProfilesMissTheCache() throws WombatActivityException
    {
        AssetProfile previous = mock(AssetProfile.class);
        when(this.delegate.resolve(any(), any(), any(), any())).thenReturn(this.activity);

        this.resolver.resolve(this.asset, this.profile, this.timeRange, AssetFilter.none());
        this.resolver.resolve(this.asset, previous, this.timeRange, AssetFilter.none());

        verify(this.delegate).resolve(this.asset, this.profile, this.timeRange, AssetFilter.none());
        verify(this.delegate).resolve(this.asset, previous, this.timeRange, AssetFilter.none());
    }

    @Test
    void differingConfigurationsMissTheCache() throws WombatActivityException
    {
        when(this.delegate.resolve(any(), any(), any(), any())).thenReturn(this.activity);

        this.configuration = new TestConfiguration("workspace-a");
        this.resolver.resolve(this.asset, this.profile, this.timeRange, AssetFilter.none());
        this.configuration = new TestConfiguration("workspace-b");
        this.resolver.resolve(this.asset, this.profile, this.timeRange, AssetFilter.none());
        this.resolver.resolve(this.asset, this.profile, this.timeRange, AssetFilter.none());

        verify(this.delegate, times(2)).resolve(any(), any(), any(), any());
    }

    @Test
    void failuresAreNotCached() throws WombatActivityException
    {
        AssetFilter filter = AssetFilter.none();
        when(this.delegate.resolve(this.asset, this.profile, this.timeRange, filter))
            .thenThrow(new WombatActivityException("rate limited"))
            .thenReturn(this.activity);

        assertThrows(WombatActivityException.class, () -> this.resolver.resolve(this.asset, this.profile, this.timeRange, filter));
        assertEquals(this.activity, this.resolver.resolve(this.asset, this.profile, this.timeRange, filter));
        verify(this.delegate, times(2)).resolve(this.asset, this.profile, this.timeRange, filter);
    }

    private record TestConfiguration(String scope) implements AssetConfiguration {}

    private record TestCacheProperties() implements ResolverCacheProperties
    {
        @Override
        public String module()
        {
            return "anthropic";
        }

        @Override
        public long maximumSize()
        {
            return 100;
        }

        @Override
        public Duration expireAfterWrite()
        {
            return Duration.ofMinutes(30);
        }
    }
}
