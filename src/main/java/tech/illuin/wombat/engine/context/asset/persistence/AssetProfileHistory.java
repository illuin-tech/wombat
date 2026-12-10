package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import tech.illuin.wombat.core.asset.profile.RecordedProfile;

import java.time.Instant;

/**
 * A period over which an asset had one profile, declared or inferred: impacts and costs are evaluated, over each period,
 * with its profile. Periods outlive the asset (no foreign key). Only {@link #validTo} is ever updated, when the period is
 * closed.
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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public ProfileKind kind;

    /**
     * A declared profile as it is written in the asset's definition; an inferred one as its module's profile-resolver
     * recorded it, in {@link #format}, which only the resolver reads.
     */
    @Column(nullable = false)
    public String profile;

    /** The format an inferred profile is recorded in, {@code null} for a declared one. */
    @Column
    public String format;

    /** The declared period an inferred profile was inferred from, {@code null} for a declared one. */
    @Column(name = "declared_id", columnDefinition = "INTEGER")
    public Long declaredId;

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
        period.kind = ProfileKind.DECLARED;
        period.profile = profile;
        period.validFrom = validFrom;
        return period;
    }

    /**
     * @param declared the declared period {@code recorded} was inferred from
     */
    public static AssetProfileHistory inferred(AssetProfileHistory declared, RecordedProfile recorded, Instant validFrom)
    {
        AssetProfileHistory period = new AssetProfileHistory();
        period.assetId = declared.assetId;
        period.environmentId = declared.environmentId;
        period.assetType = declared.assetType;
        period.kind = ProfileKind.INFERRED;
        period.profile = recorded.payload();
        period.format = recorded.format();
        period.declaredId = declared.id;
        period.validFrom = validFrom;
        return period;
    }

    /** The inferred profile as its module recorded it, {@code null} for a declared one. */
    public RecordedProfile recorded()
    {
        return this.kind == ProfileKind.INFERRED ? new RecordedProfile(this.format, this.profile) : null;
    }

    /** Whether it lasted no time at all, e.g. replaced by a change at the same instant. */
    public boolean isEmpty()
    {
        return this.validTo != null && !this.validFrom.isBefore(this.validTo);
    }
}
