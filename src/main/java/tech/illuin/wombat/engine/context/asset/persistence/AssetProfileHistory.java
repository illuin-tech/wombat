package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "asset_profile_history")
public class AssetProfileHistory extends AssetHistoryRow
{
    @Column(name = "asset_type", nullable = false)
    public String assetType;

    @Column(nullable = false)
    public String profile;

    @Override
    public String value()
    {
        return this.profile;
    }

    public static AssetProfileHistory of(String assetId, String environmentId, String assetType, Instant validFrom, String profile)
    {
        AssetProfileHistory row = new AssetProfileHistory();
        row.assetId = assetId;
        row.environmentId = environmentId;
        row.assetType = assetType;
        row.validFrom = validFrom;
        row.profile = profile;
        return row;
    }
}
