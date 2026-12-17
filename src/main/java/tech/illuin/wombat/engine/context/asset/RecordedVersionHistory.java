package tech.illuin.wombat.engine.context.asset;

import jakarta.enterprise.context.ApplicationScoped;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedServerProfile;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.engine.context.asset.persistence.AssetHistoryRow;
import tech.illuin.wombat.engine.context.asset.persistence.AssetHistoryRowRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetSettingsHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetSettingsHistoryRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * What the assets declared over time, read from the tables {@link AssetHistoryRecorder} appends to on each change of a
 * part, their profiles and their settings, and from those {@link InferredProfileRecorder} appends the profiles inferred
 * from them to.
 * <p>
 * A row that cannot be read back, e.g. written by a module since changed, or for another asset-type, takes the asset's
 * current value, with a warning.
 */
@ApplicationScoped
public class RecordedVersionHistory implements VersionHistory
{
    private final AssetProfileHistoryRepository profiles;
    private final AssetSettingsHistoryRepository settings;
    private final AssetInferredProfileHistoryRepository inferred;
    private final JsonMapper mapper;

    /* What the databases store: a range reaching past these reads up to them */
    private static final Instant EARLIEST = Instant.EPOCH;
    private static final Instant LATEST = Instant.parse("9999-12-31T00:00:00Z");
    private static final Logger logger = LoggerFactory.getLogger(RecordedVersionHistory.class);

    public RecordedVersionHistory(
        AssetProfileHistoryRepository profiles,
        AssetSettingsHistoryRepository settings,
        AssetInferredProfileHistoryRepository inferred,
        JsonMapper mapper
    ) {
        this.profiles = profiles;
        this.settings = settings;
        this.inferred = inferred;
        this.mapper = mapper;
    }

    @Override
    public Versioned<AssetProfile> profiles(Asset asset, TimeRange range)
    {
        return this.timeline(asset, range, this.profiles, asset.profile(), (AssetProfileHistory row) -> this.sameType(asset, row.assetType)
            ? this.read(asset, row.profile, null).profile()
            : asset.profile()
        );
    }

    @Override
    public Versioned<Settings> settings(Asset asset, TimeRange range)
    {
        return this.timeline(asset, range, this.settings, asset.settings(), (AssetSettingsHistory row) -> this.sameType(asset, row.assetType)
            ? this.read(asset, null, row.settings).settings()
            : asset.settings()
        );
    }

    @Override
    public Versioned<Optional<AssetProfile>> inferred(Asset asset, TimeRange range)
    {
        return this.timeline(asset, range, this.inferred, Optional.empty(), row -> row.profile == null
            ? Optional.empty()
            : Optional.of(this.mapper.readValue(row.profile, RecordedServerProfile.class))
        );
    }

    /**
     * @param read reads a row, failing with an unchecked exception when it cannot
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private <R extends AssetHistoryRow, T> Versioned<T> timeline(Asset asset, TimeRange range, AssetHistoryRowRepository<R> repository, T current, Function<R, T> read)
    {
        List<R> rows = repository.findTimeline(asset.identity().id(), asset.identity().environmentId(), bounded(range.start()), bounded(range.end()));
        if (rows.isEmpty())
            return Versioned.of(current);

        List<Versioned.Version<T>> versions = new ArrayList<>();
        for (int i = 0 ; i < rows.size() ; i++)
        {
            R row = rows.get(i);
            Instant end = i + 1 < rows.size() ? rows.get(i + 1).validFrom : Instant.MAX;
            T value;
            try {
                value = read.apply(row);
            }
            catch (RuntimeException e) {
                logger.warn("Cannot read back a {} of asset {} from {}, taking the current one: {}", row.getClass().getSimpleName(), asset.identity().id(), row.validFrom, e.getMessage());
                value = current;
            }
            versions.add(new Versioned.Version<>(TimeRange.between(row.validFrom, end), value));
        }
        return new Versioned<>(current, versions);
    }

    private boolean sameType(Asset asset, String assetType)
    {
        if (asset.identity().assetType().equals(assetType))
            return true;
        logger.warn("Asset {} was of type {} before, taking its current part rather than the one recorded then", asset.identity().id(), assetType);
        return false;
    }

    /**
     * @return {@code asset} with the profile or the settings recorded, read with its module; its current ones where they
     *         are {@code null}
     */
    private Asset read(Asset asset, String profile, String settings)
    {
        try {
            ObjectNode node = this.mapper.valueToTree(asset);
            if (profile != null)
                node.set("profile", this.mapper.readTree(profile));
            if (settings != null)
                node.set("settings", this.mapper.readTree(settings));
            return this.mapper.treeToValue(node, Asset.class);
        }
        catch (JacksonException e) {
            throw new IllegalStateException(e.getOriginalMessage(), e);
        }
    }

    private static Instant bounded(Instant instant)
    {
        if (instant.isBefore(EARLIEST))
            return EARLIEST;
        return instant.isAfter(LATEST) ? LATEST : instant;
    }
}
