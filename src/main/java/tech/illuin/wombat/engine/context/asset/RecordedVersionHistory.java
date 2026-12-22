package tech.illuin.wombat.engine.context.asset;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.SparseVersioned;
import tech.illuin.wombat.core.asset.Versioned;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.RecordedOrigin;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetHistoryRow;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What the assets declared over time, read from the rows {@link AssetHistoryRecorder} appends on each change of their
 * profile, and the profiles resolved from them, which the monitor submits (a worker's through its declaration).
 * <p>
 * A declared profile that cannot be read back, e.g. written by a module since changed, or for another asset-type, takes
 * the asset's current one, with a warning; a resolved one is then left out.
 * <p>
 * Typed as itself alone: the {@link VersionHistory} the core is handed is produced by mode, see
 * {@link tech.illuin.wombat.engine.module.WombatCoreConfig}.
 */
@ApplicationScoped
@Typed(RecordedVersionHistory.class)
public class RecordedVersionHistory implements VersionHistory
{
    private final AssetProfileHistoryRepository profiles;
    private final AssetInferredProfileHistoryRepository inferred;
    private final JsonMapper mapper;

    /* What the databases store: a range reaching past these reads up to them */
    private static final Instant EARLIEST = Instant.EPOCH;
    private static final Instant LATEST = Instant.parse("9999-12-31T00:00:00Z");

    private static final Logger logger = LoggerFactory.getLogger(RecordedVersionHistory.class);

    public RecordedVersionHistory(
        AssetProfileHistoryRepository profiles,
        AssetInferredProfileHistoryRepository inferred,
        JsonMapper mapper
    ) {
        this.profiles = profiles;
        this.inferred = inferred;
        this.mapper = mapper;
    }

    @Override
    public Versioned<Profile> profiles(Asset asset, TimeRange range)
    {
        List<AssetProfileHistory> rows = this.profiles.findTimeline(asset.identity().id(), asset.identity().environmentId(), bounded(range.start()), bounded(range.end()));
        if (rows.isEmpty())
            return Versioned.of(asset.profile());

        List<Versioned.Version<Profile>> versions = new ArrayList<>();
        for (int i = 0 ; i < rows.size() ; i++)
        {
            AssetProfileHistory row = rows.get(i);
            versions.add(new Versioned.Version<>(TimeRange.between(row.validFrom, end(rows, i)), this.readDeclared(asset, row)));
        }
        return new Versioned<>(asset.profile(), versions);
    }

    @Override
    public SparseVersioned<ResolvedProfile> inferred(Asset asset, TimeRange range)
    {
        List<AssetInferredProfileHistory> rows = this.inferred.findTimeline(asset.identity().id(), asset.identity().environmentId(), bounded(range.start()), bounded(range.end()));
        List<Versioned.Version<ResolvedProfile>> versions = new ArrayList<>();
        for (int i = 0 ; i < rows.size() ; i++)
        {
            AssetInferredProfileHistory row = rows.get(i);
            if (row.profile == null)
                continue;
            Instant end = end(rows, i);
            this.readResolved(asset, row).ifPresent(resolved -> versions.add(new Versioned.Version<>(TimeRange.between(row.validFrom, end), resolved)));
        }
        return new SparseVersioned<>(versions);
    }

    /**
     * Resolved from a profile edited since, it is not recorded. Of the same profile as the last row, it only updates the
     * origin and warnings of that row. Into a gap following an edit, it fills the gap from its start; with nothing resolved
     * before, it starts when the asset began declaring its profile; else it starts at {@code at}, or at the last row
     * should {@code at} come before it (e.g. sent late by a worker, or on a clock behind), so that it never reaches back
     * past an edit.
     * <p>
     * Its reads and its write each have their own transaction, so that the write waits for its turn when another one is
     * in progress.
     */
    @Override
    public void submit(Asset asset, ResolvedProfile resolved, Instant at)
    {
        String assetId = asset.identity().id();
        String environmentId = asset.identity().environmentId();
        /* Read before the declared profile, so that an edit in between is seen */
        Optional<AssetInferredProfileHistory> last = this.inferred.findLatest(assetId, environmentId);
        Optional<AssetProfileHistory> declared = this.profiles.findLatest(assetId, environmentId);
        if (declared.isEmpty())
        {
            logger.debug("Not recording the profile resolved for asset {} of environment {}: it has no history", assetId, environmentId);
            return;
        }
        if (!this.readDeclared(asset, declared.get()).equals(asset.profile()))
        {
            logger.debug("Not recording the profile resolved for asset {} of environment {}: its declared profile was edited since", assetId, environmentId);
            return;
        }

        String profile = this.mapper.writeValueAsString(resolved.profile());
        String origin = this.mapper.writeValueAsString(RecordedOrigin.of(resolved.origin()));
        String warnings = this.mapper.writeValueAsString(resolved.warnings());
        if (last.filter(row -> profile.equals(row.profile)).isPresent())
        {
            if (!origin.equals(last.get().origin) || !warnings.equals(last.get().warnings))
                this.inferred.fill(last.get(), profile, origin, warnings);
            return;
        }

        Instant from = last.map(row -> row.validFrom.isAfter(at) ? row.validFrom : at).orElse(declared.get().validFrom);
        if (last.filter(row -> row.profile == null).isPresent())
            this.inferred.fill(last.get(), profile, origin, warnings);
        else
            this.inferred.append(AssetInferredProfileHistory.of(assetId, environmentId, from, profile, origin, warnings));
        logger.info("Recorded a new profile resolved for asset {} of environment {}", assetId, environmentId);
    }

    /* One row failing to be read back leaves the others read */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Profile readDeclared(Asset asset, AssetProfileHistory row)
    {
        if (!this.sameType(asset, row.assetType))
            return asset.profile();
        try {
            return this.read(asset, row.profile);
        }
        catch (RuntimeException e) {
            logger.warn("Cannot read back a profile of asset {} from {}, taking the current one: {}", asset.identity().id(), row.validFrom, e.getMessage());
            return asset.profile();
        }
    }

    /**
     * @return the profile resolved in {@code row}, read with the module of {@code asset}; empty, with a warning, when it
     *         cannot be read back
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<ResolvedProfile> readResolved(Asset asset, AssetInferredProfileHistory row)
    {
        try {
            return Optional.of(new ResolvedProfile(
                this.read(asset, row.profile),
                row.origin == null ? null : this.mapper.readValue(row.origin, RecordedOrigin.class),
                row.warnings == null ? List.of() : List.of(this.mapper.readValue(row.warnings, String[].class))
            ));
        }
        catch (RuntimeException e) {
            logger.warn("Cannot read back a profile resolved for asset {} from {}, leaving it out: {}", asset.identity().id(), row.validFrom, e.getMessage());
            return Optional.empty();
        }
    }

    private boolean sameType(Asset asset, String assetType)
    {
        if (asset.identity().assetType().equals(assetType))
            return true;
        logger.warn("Asset {} was of type {} before, taking its current profile rather than the one recorded then", asset.identity().id(), assetType);
        return false;
    }

    /**
     * @return {@code profile} read with the module of {@code asset}
     */
    private Profile read(Asset asset, String profile)
    {
        try {
            ObjectNode node = this.mapper.valueToTree(asset);
            node.set("profile", this.mapper.readTree(profile));
            return this.mapper.treeToValue(node, Asset.class).profile();
        }
        catch (JacksonException e) {
            throw new IllegalStateException(e.getOriginalMessage(), e);
        }
    }

    private static Instant end(List<? extends AssetHistoryRow> rows, int i)
    {
        return i + 1 < rows.size() ? rows.get(i + 1).validFrom : Instant.MAX;
    }

    private static Instant bounded(Instant instant)
    {
        if (instant.isBefore(EARLIEST))
            return EARLIEST;
        return instant.isAfter(LATEST) ? LATEST : instant;
    }
}
