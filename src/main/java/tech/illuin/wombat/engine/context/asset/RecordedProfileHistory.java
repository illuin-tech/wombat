package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.ProfilePeriod;
import tech.illuin.wombat.core.context.ProfileHistory;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The profiles assets had over time, read from their {@link AssetProfileHistory}: the declared ones, which
 * {@link AssetHistoryRecorder} keeps for every change, and the inferred ones, which {@link InferredProfileRecorder}
 * keeps.
 * <p>
 * A recorded profile is read back within the asset's current definition, as the asset itself is read. One that cannot
 * be (e.g. recorded for another type of asset, or no longer valid) declares the asset's current profile, as does an
 * asset with no period over a range: the history only starts with the periods recorded.
 * <p>
 * The inferred profiles of a declared period are those inferred from it. When none was recorded, or one cannot be read
 * back, none is told, and the profile is inferred as it is now.
 */
@ApplicationScoped
public class RecordedProfileHistory implements ProfileHistory
{
    /* The span every persistence backend stores: ranges may start at Instant.MIN or end at Instant.MAX */
    private static final Instant EARLIEST = Instant.EPOCH;
    private static final Instant LATEST = Instant.parse("9999-12-31T23:59:59Z");

    private final AssetProfileHistoryRepository repository;
    private final JsonMapper mapper;
    private final InferredProfileCodec codec;

    private static final Logger logger = LoggerFactory.getLogger(RecordedProfileHistory.class);

    public RecordedProfileHistory(AssetProfileHistoryRepository repository, JsonMapper mapper, InferredProfileCodec codec)
    {
        this.repository = repository;
        this.mapper = mapper;
        this.codec = codec;
    }

    @Override
    public List<ProfilePeriod> periods(Asset asset, TimeRange range)
    {
        Instant start = range.start().isBefore(EARLIEST) ? EARLIEST : range.start();
        Instant end = range.end().isAfter(LATEST) ? LATEST : range.end();
        if (!start.isBefore(end))
            return List.of();

        List<ProfilePeriod> periods = new ArrayList<>();
        for (AssetProfileHistory period : this.repository.findOverlapping(asset.identity().id(), asset.identity().environmentId(), ProfileKind.DECLARED, start, end))
        {
            if (isEmpty(period))
                continue;
            periods.add(ProfilePeriod.of(range(period), this.profile(period, asset)));
        }
        return periods;
    }

    @Override
    public List<ProfilePeriod> inferred(Asset asset, ProfilePeriod declared)
    {
        Instant start = declared.range().start().isBefore(EARLIEST) ? EARLIEST : declared.range().start();
        Instant end = declared.range().end().isAfter(LATEST) ? LATEST : declared.range().end();
        if (!start.isBefore(end))
            return List.of();

        /* The declared periods with the declared profile over the range, which the inferred ones were inferred from */
        List<Long> sources = this.repository.findOverlapping(asset.identity().id(), asset.identity().environmentId(), ProfileKind.DECLARED, start, end).stream()
            .filter(period -> !isEmpty(period))
            .filter(period -> this.profile(period, asset).equals(declared.profile()))
            .map(period -> period.id)
            .toList();
        if (sources.isEmpty())
            return List.of();

        List<ProfilePeriod> periods = new ArrayList<>();
        for (AssetProfileHistory period : this.repository.findInferred(sources, start, end))
        {
            if (isEmpty(period))
                continue;
            Optional<AssetProfile> profile = this.codec.decode(period.profileClass, period.profile);
            if (profile.isEmpty())
            {
                logger.warn("Cannot read back the profile inferred for asset {} in period {}, inferring it as it is now", asset.identity(), period.id);
                return List.of();
            }
            periods.add(ProfilePeriod.of(range(period), profile.get()));
        }
        return periods;
    }

    private static boolean isEmpty(AssetProfileHistory period)
    {
        return period.validTo != null && !period.validFrom.isBefore(period.validTo);
    }

    private static TimeRange range(AssetProfileHistory period)
    {
        return TimeRange.between(period.validFrom, period.validTo != null ? period.validTo : Instant.MAX);
    }

    /**
     * @return the profile {@code period} recorded, the current one of {@code asset} when it cannot be read back for it
     */
    private AssetProfile profile(AssetProfileHistory period, Asset asset)
    {
        if (!period.assetType.equals(asset.identity().assetType()))
        {
            logger.debug("Period {} of asset {} was recorded for asset-type {}, evaluating with its current profile", period.id, asset.identity(), period.assetType);
            return asset.profile();
        }
        return this.read(period, asset).orElseGet(asset::profile);
    }

    /* A profile that cannot be read leaves its period evaluated as declared now, rather than failing the asset's evaluation */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<AssetProfile> read(AssetProfileHistory period, Asset asset)
    {
        try {
            ObjectNode definition = this.mapper.valueToTree(asset);
            definition.set("profile", this.mapper.readTree(period.profile));
            Asset recorded = this.mapper.treeToValue(definition, Asset.class);
            return recorded instanceof UnrecognizedAsset || recorded == null ? Optional.empty() : Optional.ofNullable(recorded.profile());
        }
        catch (Exception e) {
            logger.warn("Cannot read the profile of period {} of asset {}, evaluating with its current profile: {}", period.id, asset.identity(), e.getMessage());
            return Optional.empty();
        }
    }
}
