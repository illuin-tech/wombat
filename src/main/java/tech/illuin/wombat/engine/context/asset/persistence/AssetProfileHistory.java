package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A period over which an asset declared one profile: impacts and costs are evaluated, over each period, with its
 * profile, or with the one inferred from it when it is left to infer. Periods outlive the asset (no foreign key). Only
 * {@link #validTo} is ever updated, when the period is closed.
 */
@Entity
@Table(name = "asset_profile_history")
public class AssetProfileHistory
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    public Long id;

    @Column(name = "asset_id", nullable = false)
    public String assetId;

    @Column(name = "environment_id", nullable = false)
    public String environmentId;

    /** The type of the asset the profile belongs to: a profile is only read back for an asset of that type. */
    @Column(name = "asset_type", nullable = false)
    public String assetType;

    /** The profile as it is written in the asset's definition. */
    @Column(nullable = false)
    public String profile;

    @Column(name = "valid_from", nullable = false, columnDefinition = "INTEGER")
    public Instant validFrom;

    /** {@code null} while the period is open: its profile is the asset's current one. */
    @Column(name = "valid_to", columnDefinition = "INTEGER")
    public Instant validTo;

    public static AssetProfileHistory of(AssetEntity asset, String profile, Instant validFrom)
    {
        AssetProfileHistory period = new AssetProfileHistory();
        period.assetId = asset.id;
        period.environmentId = asset.environmentId;
        period.assetType = asset.type;
        period.profile = profile;
        period.validFrom = validFrom;
        return period;
    }

    /** Whether it lasted no time at all, e.g. replaced by a change at the same instant. */
    public boolean isEmpty()
    {
        return this.validTo != null && !this.validFrom.isBefore(this.validTo);
    }
}
