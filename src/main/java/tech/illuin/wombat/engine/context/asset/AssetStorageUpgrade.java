package tech.illuin.wombat.engine.context.asset;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;

import java.util.List;

/**
 * Moves the configuration fields of the assets stored before configurations were out of their base, into an open
 * period of their configuration history from their creation: telling which fields make an asset's configuration needs
 * its module, which a database migration does not have. Run at every startup, after the migrations and before the
 * reconciliation; an asset already stored in parts is left as is.
 */
@ApplicationScoped
public class AssetStorageUpgrade
{
    /* After the persistence setup (1000), before the reconciliation (2000) */
    static final int STARTUP_PRIORITY_UPGRADE = 1500;

    private final EntityManager entityManager;
    private final AssetConfigurationHistoryRepository configurations;
    private final AssetDefinitions definitions;

    private static final Logger logger = LoggerFactory.getLogger(AssetStorageUpgrade.class);

    public AssetStorageUpgrade(EntityManager entityManager, AssetConfigurationHistoryRepository configurations, AssetDefinitions definitions)
    {
        this.entityManager = entityManager;
        this.configurations = configurations;
        this.definitions = definitions;
    }

    @Transactional
    void onStart(@Observes @Priority(STARTUP_PRIORITY_UPGRADE) StartupEvent event)
    {
        int upgraded = this.upgrade();
        if (upgraded > 0)
            logger.info("Moved the configuration of {} assets to their configuration history", upgraded);
    }

    /**
     * @return the number of assets whose configuration was moved
     */
    @Transactional
    public int upgrade()
    {
        int upgraded = 0;
        List<AssetEntity> assets = this.entityManager.createQuery("FROM AssetEntity", AssetEntity.class).getResultList();
        for (AssetEntity asset : assets)
        {
            if (this.upgrade(asset))
                upgraded++;
        }
        return upgraded;
    }

    /* An asset whose base still holds its configuration was stored whole: its base makes its configuration */
    private boolean upgrade(AssetEntity asset)
    {
        String configuration = this.definitions.configurationOf(asset.base);
        if (configuration == null)
            return false;

        asset.base = this.definitions.split(asset.properties).base();
        AssetConfigurationHistory period = AssetConfigurationHistory.of(asset, configuration, asset.createdAt);
        if (asset.deletedAt != null)
            period.validTo = asset.deletedAt;
        this.configurations.persist(period);
        return true;
    }
}
