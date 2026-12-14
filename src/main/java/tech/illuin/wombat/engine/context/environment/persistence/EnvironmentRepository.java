package tech.illuin.wombat.engine.context.environment.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentFilter;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.util.List;
import java.util.Optional;

/**
 * Visible environments are those not soft-deleted, as the API sees them; active ones are also not disabled, as
 * processing sees them.
 */
@ApplicationScoped
public class EnvironmentRepository extends Repository<EnvironmentEntity, String>
{
    public EnvironmentRepository()
    {
        super(EnvironmentEntity.class);
    }

    public List<EnvironmentEntity> findActive()
    {
        return getEntityManager()
            .createQuery("FROM EnvironmentEntity WHERE deletedAt IS NULL AND disabledAt IS NULL", EnvironmentEntity.class)
            .getResultList();
    }

    public List<EnvironmentEntity> findVisible()
    {
        return getEntityManager()
            .createQuery("FROM EnvironmentEntity WHERE deletedAt IS NULL", EnvironmentEntity.class)
            .getResultList();
    }

    /**
     * @return the visible environments matching the filter, by name then id
     */
    public Page<EnvironmentEntity> findVisible(EnvironmentFilter filter, Slice slice)
    {
        Where where = new Where()
            .and("e.deletedAt IS NULL")
            .contains(filter.query(), "e.id", "e.name", "e.description")
            .anyOf(filter.statuses().stream().map(EnvironmentRepository::condition).toList());
        return this.findPage(where, "LOWER(e.name), e.id", slice);
    }

    public Optional<EnvironmentEntity> findVisibleById(String id)
    {
        return getEntityManager()
            .createQuery("FROM EnvironmentEntity WHERE id = :id AND deletedAt IS NULL", EnvironmentEntity.class)
            .setParameter("id", id)
            .getResultStream()
            .findFirst();
    }

    public Optional<EnvironmentEntity> findVisibleByUuid(String uuid)
    {
        return getEntityManager()
            .createQuery("FROM EnvironmentEntity WHERE uuid = :uuid AND deletedAt IS NULL", EnvironmentEntity.class)
            .setParameter("uuid", uuid)
            .getResultStream()
            .findFirst();
    }

    private static Where condition(EnvironmentFilter.Status status)
    {
        return switch (status)
        {
            case ACTIVE -> new Where().and("e.disabledAt IS NULL");
            case DISABLED -> new Where().and("e.disabledAt IS NOT NULL");
            /* Bound rather than a literal: the column is an integer */
            case PROVISIONED -> new Where().and("e.provisioned = :provisioned", "provisioned", true);
        };
    }
}
