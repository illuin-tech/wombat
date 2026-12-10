package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The periods of the assets' profiles: the declared ones, and the inferred ones, each pointing to the declared one it
 * was inferred from.
 */
@ApplicationScoped
public class AssetProfileHistoryRepository extends Repository<AssetProfileHistory, Long>
{
    public AssetProfileHistoryRepository()
    {
        super(AssetProfileHistory.class);
    }

    /**
     * @return the declared periods of an asset of an environment overlapping {@code [start, end)}, oldest first
     */
    @Transactional
    public List<AssetProfileHistory> findOverlapping(String assetId, String environmentId, Instant start, Instant end)
    {
        return getEntityManager()
            .createQuery(
                "FROM AssetProfileHistory WHERE assetId = :assetId AND environmentId = :environmentId AND kind = :kind"
                + " AND validFrom < :end AND (validTo IS NULL OR validTo > :start) ORDER BY validFrom, id",
                AssetProfileHistory.class
            )
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setParameter("kind", ProfileKind.DECLARED)
            .setParameter("start", start)
            .setParameter("end", end)
            .getResultList();
    }

    /**
     * @return the periods inferred from one of the {@code declared} periods overlapping {@code [start, end)}, oldest first
     */
    @Transactional
    public List<AssetProfileHistory> findInferred(Collection<Long> declared, Instant start, Instant end)
    {
        if (declared.isEmpty())
            return List.of();
        return getEntityManager()
            .createQuery(
                "FROM AssetProfileHistory WHERE kind = :kind AND declaredId IN :declared"
                + " AND validFrom < :end AND (validTo IS NULL OR validTo > :start) ORDER BY validFrom, id",
                AssetProfileHistory.class
            )
            .setParameter("kind", ProfileKind.INFERRED)
            .setParameter("declared", declared)
            .setParameter("start", start)
            .setParameter("end", end)
            .getResultList();
    }

    /**
     * @return every period of an asset of an environment, declared and inferred, oldest first
     */
    @Transactional
    public List<AssetProfileHistory> findByAsset(String assetId, String environmentId)
    {
        return getEntityManager()
            .createQuery("FROM AssetProfileHistory WHERE assetId = :assetId AND environmentId = :environmentId ORDER BY validFrom, id", AssetProfileHistory.class)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .getResultList();
    }

    /**
     * @return the open period of an asset of an environment of a kind: its current declared profile, or the profile
     * inferred last
     */
    @Transactional
    public Optional<AssetProfileHistory> findOpen(String assetId, String environmentId, ProfileKind kind)
    {
        return getEntityManager()
            .createQuery(
                "FROM AssetProfileHistory WHERE assetId = :assetId AND environmentId = :environmentId AND kind = :kind AND validTo IS NULL"
                + " ORDER BY validFrom DESC, id DESC",
                AssetProfileHistory.class
            )
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setParameter("kind", kind)
            .setMaxResults(1)
            .getResultStream()
            .findFirst();
    }

    /**
     * Closes every open period of a kind of the asset, even one opened twice at once by two instances.
     */
    @Transactional
    public void closeOpen(String assetId, String environmentId, ProfileKind kind, Instant validTo)
    {
        getEntityManager()
            .createQuery("UPDATE AssetProfileHistory SET validTo = :validTo WHERE assetId = :assetId AND environmentId = :environmentId AND kind = :kind AND validTo IS NULL")
            .setParameter("validTo", validTo)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setParameter("kind", kind)
            .executeUpdate();
    }

    /**
     * Opens {@code period}, closing the open one of its asset and kind when it starts.
     */
    @Transactional
    public void open(AssetProfileHistory period)
    {
        this.closeOpen(period.assetId, period.environmentId, period.kind, period.validFrom);
        this.persist(period);
    }
}
