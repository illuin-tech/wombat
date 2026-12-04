package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A period over which an asset had one profile, declared or inferred: impacts and costs are evaluated, over each
 * period, with its profile. Periods outlive the asset (no foreign key). Only {@link #validTo} is ever updated, when the
 * period is closed.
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

    /** A declared profile as it is written in the asset's definition, an inferred one as its {@link #profileClass} writes it. */
    @Column(nullable = false)
    public String profile;

    /** The class an inferred profile is read back as, {@code null} for a declared one. */
    @Column(name = "profile_class")
    public String profileClass;

    /** The declared period an inferred profile was inferred from, {@code null} for a declared one. */
    @Column(name = "declared_id", columnDefinition = "INTEGER")
    public Long declaredId;

    @Column(name = "valid_from", nullable = false, columnDefinition = "INTEGER")
    public Instant validFrom;

    /** {@code null} while the period is open: its profile is the asset's current one. */
    @Column(name = "valid_to", columnDefinition = "INTEGER")
    public Instant validTo;

    public static AssetProfileHistory declared(AssetEntity asset, String profile, Instant validFrom)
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
     * @param declared the declared period {@code profile} was inferred from
     */
    public static AssetProfileHistory inferred(AssetProfileHistory declared, String profileClass, String profile, Instant validFrom)
    {
        AssetProfileHistory period = new AssetProfileHistory();
        period.assetId = declared.assetId;
        period.environmentId = declared.environmentId;
        period.assetType = declared.assetType;
        period.kind = ProfileKind.INFERRED;
        period.profile = profile;
        period.profileClass = profileClass;
        period.declaredId = declared.id;
        period.validFrom = validFrom;
        return period;
    }
}
