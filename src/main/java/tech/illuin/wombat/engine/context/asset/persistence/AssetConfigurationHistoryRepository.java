package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class AssetConfigurationHistoryRepository extends Repository<AssetConfigurationHistory, Long>
{
    public AssetConfigurationHistoryRepository()
    {
        super(AssetConfigurationHistory.class);
    }

    /**
     * @return the periods of an asset of an environment overlapping {@code [start, end)}, oldest first
     */
    @Transactional
    public List<AssetConfigurationHistory> findOverlapping(String assetId, String environmentId, Instant start, Instant end)
    {
        return getEntityManager()
            .createQuery(
                "FROM AssetConfigurationHistory WHERE assetId = :assetId AND environmentId = :environmentId"
                + " AND validFrom < :end AND (validTo IS NULL OR validTo > :start) ORDER BY validFrom, id",
                AssetConfigurationHistory.class
            )
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setParameter("start", start)
            .setParameter("end", end)
            .getResultList();
    }

    /**
     * @return every period of an asset of an environment, oldest first
     */
    @Transactional
    public List<AssetConfigurationHistory> findByAsset(String assetId, String environmentId)
    {
        return getEntityManager()
            .createQuery("FROM AssetConfigurationHistory WHERE assetId = :assetId AND environmentId = :environmentId ORDER BY validFrom, id", AssetConfigurationHistory.class)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .getResultList();
    }

    /**
     * @return the open period of an asset of an environment, holding its current configuration
     */
    @Transactional
    public Optional<AssetConfigurationHistory> findOpen(String assetId, String environmentId)
    {
        return getEntityManager()
            .createQuery(
                "FROM AssetConfigurationHistory WHERE assetId = :assetId AND environmentId = :environmentId AND validTo IS NULL ORDER BY validFrom DESC, id DESC",
                AssetConfigurationHistory.class
            )
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setMaxResults(1)
            .getResultStream()
            .findFirst();
    }

    /**
     * Closes every open period of the asset, even one opened twice at once by two instances.
     */
    @Transactional
    public void closeOpen(String assetId, String environmentId, Instant validTo)
    {
        getEntityManager()
            .createQuery("UPDATE AssetConfigurationHistory SET validTo = :validTo WHERE assetId = :assetId AND environmentId = :environmentId AND validTo IS NULL")
            .setParameter("validTo", validTo)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .executeUpdate();
    }

    /**
     * Opens {@code period}, closing the open one of its asset when it starts.
     */
    @Transactional
    public void open(AssetConfigurationHistory period)
    {
        this.closeOpen(period.assetId, period.environmentId, period.validFrom);
        this.persist(period);
    }
}
