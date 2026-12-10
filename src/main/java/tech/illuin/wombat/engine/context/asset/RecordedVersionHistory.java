package tech.illuin.wombat.engine.context.asset;

import jakarta.enterprise.context.ApplicationScoped;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetVersion;
import tech.illuin.wombat.core.asset.profile.RecordedProfilePeriod;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.engine.context.asset.AssetDefinitions.Parts;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The versions assets had over time, made of their profile history and their configuration history, which
 * {@link AssetHistoryRecorder} keeps for every change: a version starts whenever either does, and is read back by
 * assembling the asset's current base with the profile and the configuration it had then. The profiles inferred over a
 * version are those {@link InferredProfileRecorder} recorded from its declared profile, handed back as recorded: the
 * module's profile-resolver reads them.
 * <p>
 * A recorded part that cannot be read back (e.g. recorded for another type of asset, or no longer valid) is the asset's
 * current one; an asset with no history over a range is as it is now: the history only starts with what was recorded.
 * A part of the range one history does not cover takes the period before it, or the first one.
 */
@ApplicationScoped
public class RecordedVersionHistory implements VersionHistory
{
    /* The span every persistence backend stores: ranges may start at Instant.MIN or end at Instant.MAX */
    private static final Instant EARLIEST = Instant.EPOCH;
    private static final Instant LATEST = Instant.parse("9999-12-31T23:59:59Z");

    private final AssetProfileHistoryRepository profiles;
    private final AssetConfigurationHistoryRepository configurations;
    private final AssetDefinitions definitions;

    private static final Logger logger = LoggerFactory.getLogger(RecordedVersionHistory.class);

    public RecordedVersionHistory(
        AssetProfileHistoryRepository profiles,
        AssetConfigurationHistoryRepository configurations,
        AssetDefinitions definitions
    ) {
        this.profiles = profiles;
        this.configurations = configurations;
        this.definitions = definitions;
    }

    @Override
    public List<AssetVersion> versions(Asset asset, TimeRange range)
    {
        Instant start = range.start().isBefore(EARLIEST) ? EARLIEST : range.start();
        Instant end = range.end().isAfter(LATEST) ? LATEST : range.end();
        if (!start.isBefore(end))
            return List.of();

        List<AssetProfileHistory> declared = this.profiles.findOverlapping(asset.identity().id(), asset.identity().environmentId(), start, end).stream()
            .filter(period -> !isEmpty(period.validFrom, period.validTo))
            .toList();
        List<AssetConfigurationHistory> configured = this.configurations.findOverlapping(asset.identity().id(), asset.identity().environmentId(), start, end).stream()
            .filter(period -> !isEmpty(period.validFrom, period.validTo))
            .toList();
        if (declared.isEmpty() && configured.isEmpty())
            return List.of();

        /* A version starts with each period of either history */
        TreeSet<Instant> starts = new TreeSet<>();
        declared.forEach(period -> starts.add(period.validFrom));
        configured.forEach(period -> starts.add(period.validFrom));

        Instant last = lastEnd(Stream.concat(declared.stream().map(period -> period.validTo), configured.stream().map(period -> period.validTo)).toList());
        Parts current = this.definitions.split(asset);
        List<AssetVersion> versions = new ArrayList<>();
        for (Instant from : starts)
        {
            Instant to = Optional.ofNullable(starts.higher(from)).orElse(last != null && last.isAfter(from) ? last : Instant.MAX);
            AssetProfileHistory profile = at(declared, from, period -> period.validFrom);
            AssetConfigurationHistory configuration = at(configured, from, period -> period.validFrom);
            versions.add(this.read(asset, current, profile, configuration).over(TimeRange.between(from, to)));
        }
        return versions;
    }

    /**
     * The declared periods over the version's range with its profile are those its inferred profiles were inferred from.
     */
    @Override
    public List<RecordedProfilePeriod> inferred(Asset asset, AssetVersion version)
    {
        Instant start = version.range().start().isBefore(EARLIEST) ? EARLIEST : version.range().start();
        Instant end = version.range().end().isAfter(LATEST) ? LATEST : version.range().end();
        if (!start.isBefore(end))
            return List.of();

        Parts current = this.definitions.split(asset);
        List<Long> sources = this.profiles.findOverlapping(asset.identity().id(), asset.identity().environmentId(), start, end).stream()
            .filter(period -> !isEmpty(period.validFrom, period.validTo))
            .filter(period -> this.read(asset, current, period, null).profile().equals(version.profile()))
            .map(period -> period.id)
            .toList();

        return this.profiles.findInferred(sources, start, end).stream()
            .filter(period -> !isEmpty(period.validFrom, period.validTo))
            .map(period -> RecordedProfilePeriod.of(TimeRange.between(period.validFrom, period.validTo != null ? period.validTo : Instant.MAX), period.recorded()))
            .toList();
    }

    /**
     * @param profile       the profile period, none when {@code null}: the current profile then
     * @param configuration the configuration period, none when {@code null}: the current configuration then
     * @return the asset with that profile and configuration, over no meaningful range; a part recorded for another type
     *         of asset is the current one, as is everything when the parts cannot be read back
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private AssetVersion read(Asset asset, Parts current, AssetProfileHistory profile, AssetConfigurationHistory configuration)
    {
        TimeRange any = TimeRange.between(Instant.EPOCH, Instant.EPOCH.plusMillis(1));
        try {
            String type = asset.identity().assetType();
            String profilePart = profile != null && profile.assetType.equals(type) ? profile.profile : current.profile();
            String configurationPart = configuration != null && configuration.assetType.equals(type) ? configuration.configuration : current.configuration();
            Asset recorded = this.definitions.assemble(current.base(), profilePart, configurationPart);
            if (recorded instanceof UnrecognizedAsset)
                return AssetVersion.current(asset, any);
            return AssetVersion.current(recorded, any);
        }
        catch (Exception e) {
            logger.warn("Cannot read back a version of asset {}, evaluating with the asset as it is now: {}", asset.identity(), e.getMessage());
            return AssetVersion.current(asset, any);
        }
    }

    /**
     * @return the period of {@code sorted} active at {@code instant}: the last one starting at or before it, the first
     *         one when none does; {@code null} when there is none
     */
    private static <P> P at(List<P> sorted, Instant instant, Function<P, Instant> start)
    {
        P active = sorted.isEmpty() ? null : sorted.getFirst();
        for (P period : sorted)
        {
            if (start.apply(period).isAfter(instant))
                break;
            active = period;
        }
        return active;
    }

    /**
     * @return when the last of the periods ends once every one is closed (e.g. the asset was deleted), {@code null}
     *         while one is open
     */
    private static Instant lastEnd(List<Instant> ends)
    {
        Instant last = null;
        for (Instant end : ends)
        {
            if (end == null)
                return null;
            if (last == null || end.isAfter(last))
                last = end;
        }
        return last;
    }

    private static boolean isEmpty(Instant validFrom, Instant validTo)
    {
        return validTo != null && !validFrom.isBefore(validTo);
    }
}
