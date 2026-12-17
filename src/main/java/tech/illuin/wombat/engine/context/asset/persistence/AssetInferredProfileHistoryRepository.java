package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class AssetInferredProfileHistoryRepository extends AssetHistoryRowRepository<AssetInferredProfileHistory>
{
    public AssetInferredProfileHistoryRepository()
    {
        super(AssetInferredProfileHistory.class);
    }
}
