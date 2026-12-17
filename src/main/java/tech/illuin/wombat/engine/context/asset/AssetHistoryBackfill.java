package tech.illuin.wombat.engine.context.asset;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * Fills the history of the assets that have none from their audit, read with the modules, so that their past profiles
 * and settings are exact: the assets created before the history existed. After the first boot that does so, its one
 * query finds none.
 */
@ApplicationScoped
public class AssetHistoryBackfill
{
    private final AssetConfigHistoryRepository audit;
    private final AssetHistoryRecorder recorder;
    private final JsonMapper mapper;
    private final EntityManager entityManager;

    private static final Logger logger = LoggerFactory.getLogger(AssetHistoryBackfill.class);

    public AssetHistoryBackfill(AssetConfigHistoryRepository audit, AssetHistoryRecorder recorder, JsonMapper mapper, EntityManager entityManager)
    {
        this.audit = audit;
        this.recorder = recorder;
        this.mapper = mapper;
        this.entityManager = entityManager;
    }

    @Transactional
    void onStart(@Observes StartupEvent event)
    {
        List<AssetEntity> assets = this.entityManager.createQuery(
            "FROM AssetEntity a WHERE NOT EXISTS (FROM AssetProfileHistory h WHERE h.assetId = a.id AND h.environmentId = a.environmentId)",
            AssetEntity.class
        ).getResultList();
        if (assets.isEmpty())
            return;
        logger.info("Filling the history of {} asset(s) from their audit", assets.size());
        assets.forEach(this::backfill);
    }

    private void backfill(AssetEntity entity)
    {
        List<AssetConfigHistory> snapshots = this.audit.findByAsset(entity.id).stream()
            .filter(snapshot -> snapshot.environmentId.equals(entity.environmentId) && snapshot.action != AssetConfigAction.DELETE)
            .toList();
        for (AssetConfigHistory snapshot : snapshots)
        {
            try {
                JsonNode data = this.mapper.readTree(snapshot.snapshot).get("data");
                this.recorder.recordDeclared(this.mapper.treeToValue(data, Asset.class), snapshot.changedAt);
            }
            catch (JacksonException | IllegalArgumentException e) {
                logger.warn("Cannot read a snapshot of asset {} from {}, skipping it: {}", entity.id, snapshot.changedAt, e.getMessage());
            }
        }
        /* An asset without a readable snapshot starts with what it declares now */
        if (entity.properties != null)
            this.recorder.recordDeclared(entity.properties, snapshots.isEmpty() ? entity.createdAt : EnvironmentEntity.now());
    }
}
