package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "asset_settings_history")
public class AssetSettingsHistory extends AssetHistoryRow
{
    @Column(name = "asset_type", nullable = false)
    public String assetType;

    @Column(nullable = false)
    public String settings;

    @Override
    public String value()
    {
        return this.settings;
    }

    public static AssetSettingsHistory of(String assetId, String environmentId, String assetType, Instant validFrom, String settings)
    {
        AssetSettingsHistory row = new AssetSettingsHistory();
        row.assetId = assetId;
        row.environmentId = environmentId;
        row.assetType = assetType;
        row.validFrom = validFrom;
        row.settings = settings;
        return row;
    }
}
