package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.util.List;

@ApplicationScoped
public class AssetConfigHistoryRepository extends Repository<AssetConfigHistory, Long>
{
    public AssetConfigHistoryRepository()
    {
        super(AssetConfigHistory.class);
    }

    public List<AssetConfigHistory> findByAsset(String assetId)
    {
        return getEntityManager()
            .createQuery("FROM AssetConfigHistory WHERE assetId = :assetId ORDER BY changedAt", AssetConfigHistory.class)
            .setParameter("assetId", assetId)
            .getResultList();
    }

    /**
     * @return the changes of an asset, deleted ones included, newest first
     */
    @Transactional
    public Page<AssetConfigHistory> findPageByAsset(String assetId, Slice slice)
    {
        return this.findPage(new Where().and("e.assetId = :assetId", "assetId", assetId), "e.changedAt DESC, e.id DESC", slice);
    }
}
