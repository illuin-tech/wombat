package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * A profile resolved from what an asset declared, in three parts: the profile, one of its module's own, written as
 * itself so that it keeps the type id its module reads it back with; where it comes from; what it had to assume. None
 * after an edit of the declared profile, until one is resolved from it.
 */
@Entity
@Table(name = "asset_inferred_profile_history")
public class AssetInferredProfileHistory extends AssetHistoryRow
{
    @Column
    public String profile;

    @Column
    public String origin;

    @Column
    public String warnings;

    @Override
    public String value()
    {
        return this.profile;
    }

    /**
     * @return whether this row holds these parts
     */
    public boolean holds(String profile, String origin, String warnings)
    {
        return Objects.equals(this.profile, profile) && Objects.equals(this.origin, origin) && Objects.equals(this.warnings, warnings);
    }

    /**
     * Fills this gap, managed by the transaction it was read in, with the profile first resolved after the edit.
     */
    public void fill(String profile, String origin, String warnings)
    {
        this.profile = profile;
        this.origin = origin;
        this.warnings = warnings;
    }

    /**
     * @param profile the profile as JSON
     * @param origin the origin as JSON, a {@link tech.illuin.wombat.core.asset.profile.ProfileOrigin.Description}
     * @param warnings the warnings as a JSON array
     */
    public static AssetInferredProfileHistory of(String assetId, String environmentId, Instant validFrom, String profile, String origin, String warnings)
    {
        AssetInferredProfileHistory row = new AssetInferredProfileHistory();
        row.assetId = assetId;
        row.environmentId = environmentId;
        row.validFrom = validFrom;
        row.profile = profile;
        row.origin = origin;
        row.warnings = warnings;
        return row;
    }

    /**
     * @return a row following an edit of the declared profile, when nothing was resolved from it yet
     */
    public static AssetInferredProfileHistory gap(String assetId, String environmentId, Instant validFrom)
    {
        return of(assetId, environmentId, validFrom, null, null, null);
    }
}
