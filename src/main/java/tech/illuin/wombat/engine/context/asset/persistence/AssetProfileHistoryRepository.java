package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class AssetProfileHistoryRepository extends AssetHistoryRowRepository<AssetProfileHistory>
{
    public AssetProfileHistoryRepository()
    {
        super(AssetProfileHistory.class);
    }
}
