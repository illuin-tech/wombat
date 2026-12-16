package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A period over which an asset had one configuration: the settings its resolvers read when resolving, e.g. the scope
 * a usage API is queried over. Impacts and costs are resolved, over each period, with its configuration. Periods outlive
 * the asset (no foreign key). Only {@link #validTo} is ever updated, when the period is closed.
 */
@Entity
@Table(name = "asset_configuration_history")
public class AssetConfigurationHistory
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    public Long id;

    @Column(name = "asset_id", nullable = false)
    public String assetId;

    @Column(name = "environment_id", nullable = false)
    public String environmentId;

    /** The type of the asset the configuration belongs to: a configuration is only read back for an asset of that type. */
    @Column(name = "asset_type", nullable = false)
    public String assetType;

    /** The fields of the asset's definition its configuration is derived from, as written in it. */
    @Column(nullable = false)
    public String configuration;

    @Column(name = "valid_from", nullable = false, columnDefinition = "INTEGER")
    public Instant validFrom;

    /** {@code null} while the period is open: its configuration is the asset's current one. */
    @Column(name = "valid_to", columnDefinition = "INTEGER")
    public Instant validTo;

    public static AssetConfigurationHistory of(AssetEntity asset, String configuration, Instant validFrom)
    {
        AssetConfigurationHistory period = new AssetConfigurationHistory();
        period.assetId = asset.id;
        period.environmentId = asset.environmentId;
        period.assetType = asset.type;
        period.configuration = configuration;
        period.validFrom = validFrom;
        return period;
    }

    /** Whether it lasted no time at all, e.g. replaced by a change at the same instant. */
    public boolean isEmpty()
    {
        return this.validTo != null && !this.validFrom.isBefore(this.validTo);
    }
}
