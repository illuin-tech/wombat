package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.transaction.Transactional;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The rows of one part of what assets declared over time. Its methods open their own transaction, as the evaluator
 * reads them from its own threads.
 */
public abstract class AssetHistoryRowRepository<R extends AssetHistoryRow> extends Repository<R, Long>
{
    private final Class<R> rowClass;

    protected AssetHistoryRowRepository(Class<R> rowClass)
    {
        super(rowClass);
        this.rowClass = rowClass;
    }

    /**
     * @return the rows of an asset over {@code [start, end)}, oldest first: the one active at {@code start}, then those
     *         starting within
     */
    @Transactional
    public List<R> findTimeline(String assetId, String environmentId, Instant start, Instant end)
    {
        List<R> rows = new ArrayList<>();
        this.findActive(assetId, environmentId, start).ifPresent(rows::add);
        rows.addAll(this.getEntityManager()
            .createQuery("FROM " + this.entityName() + " WHERE assetId = :assetId AND environmentId = :environmentId AND validFrom > :start AND validFrom < :end ORDER BY validFrom, id", this.rowClass)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setParameter("start", start)
            .setParameter("end", end)
            .getResultList());
        return rows;
    }

    /**
     * @return the row of an asset active at {@code at}: the last one starting at or before it
     */
    @Transactional
    public Optional<R> findActive(String assetId, String environmentId, Instant at)
    {
        return this.getEntityManager()
            .createQuery("FROM " + this.entityName() + " WHERE assetId = :assetId AND environmentId = :environmentId AND validFrom <= :at ORDER BY validFrom DESC, id DESC", this.rowClass)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setParameter("at", at)
            .setMaxResults(1)
            .getResultStream()
            .findFirst();
    }

    /**
     * @return the last row of an asset, the one active now
     */
    @Transactional
    public Optional<R> findLatest(String assetId, String environmentId)
    {
        return this.getEntityManager()
            .createQuery("FROM " + this.entityName() + " WHERE assetId = :assetId AND environmentId = :environmentId ORDER BY validFrom DESC, id DESC", this.rowClass)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .setMaxResults(1)
            .getResultStream()
            .findFirst();
    }

    /**
     * @return every row of an asset, oldest first
     */
    @Transactional
    public List<R> findByAsset(String assetId, String environmentId)
    {
        return this.getEntityManager()
            .createQuery("FROM " + this.entityName() + " WHERE assetId = :assetId AND environmentId = :environmentId ORDER BY validFrom, id", this.rowClass)
            .setParameter("assetId", assetId)
            .setParameter("environmentId", environmentId)
            .getResultList();
    }

    @Transactional
    public void append(R row)
    {
        this.persist(row);
    }

    private String entityName()
    {
        return this.rowClass.getSimpleName();
    }
}
