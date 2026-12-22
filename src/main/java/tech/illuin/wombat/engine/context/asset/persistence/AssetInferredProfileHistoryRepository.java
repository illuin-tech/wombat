package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class AssetInferredProfileHistoryRepository extends AssetHistoryRowRepository<AssetInferredProfileHistory>
{
    public AssetInferredProfileHistoryRepository()
    {
        super(AssetInferredProfileHistory.class);
    }

    /**
     * Fills a gap with the profile first resolved after the edit, or gives a row the last origin and warnings of the
     * profile it holds.
     */
    @Transactional
    public void fill(AssetInferredProfileHistory row, String profile, String origin, String warnings)
    {
        this.getEntityManager()
            .createQuery("UPDATE AssetInferredProfileHistory SET profile = :profile, origin = :origin, warnings = :warnings WHERE id = :id")
            .setParameter("profile", profile)
            .setParameter("origin", origin)
            .setParameter("warnings", warnings)
            .setParameter("id", row.id)
            .executeUpdate();
    }
}
