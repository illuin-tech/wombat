package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A profile inferred from what an asset declared, in the core's neutral form; none after an edit of the declared
 * profile or settings, until one is inferred from them.
 */
@Entity
@Table(name = "asset_inferred_profile_history")
public class AssetInferredProfileHistory extends AssetHistoryRow
{
    @Column
    public String profile;

    @Override
    public String value()
    {
        return this.profile;
    }

    /**
     * @param profile null after an edit, when nothing was inferred yet
     */
    public static AssetInferredProfileHistory of(String assetId, String environmentId, Instant validFrom, String profile)
    {
        AssetInferredProfileHistory row = new AssetInferredProfileHistory();
        row.assetId = assetId;
        row.environmentId = environmentId;
        row.validFrom = validFrom;
        row.profile = profile;
        return row;
    }
}
