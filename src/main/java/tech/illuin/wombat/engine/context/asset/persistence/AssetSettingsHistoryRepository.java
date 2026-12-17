package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class AssetSettingsHistoryRepository extends AssetHistoryRowRepository<AssetSettingsHistory>
{
    public AssetSettingsHistoryRepository()
    {
        super(AssetSettingsHistory.class);
    }
}
