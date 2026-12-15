package tech.illuin.wombat.engine.context.environment.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentFilter;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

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
     * @param workspaceId {@code null} for the default workspace
     * @return the visible environments of the workspace matching the filter, by name then id
     */
    public Page<EnvironmentEntity> findVisible(String workspaceId, EnvironmentFilter filter, Slice slice)
    {
        Where where = new Where()
            .and("e.deletedAt IS NULL")
            .inWorkspace(workspaceId)
            .contains(filter.query(), "e.id", "e.name", "e.description")
            .anyOf(filter.statuses().stream().map(EnvironmentRepository::condition).toList());
        return this.findPage(where, "LOWER(e.name), e.id", slice);
    }

    /**
     * @return the number of visible environments per workspace id; workspaces without any are absent
     */
    public Map<String, Long> countVisibleByWorkspace(Collection<String> workspaceIds)
    {
        if (workspaceIds.isEmpty())
            return Map.of();
        return getEntityManager()
            .createQuery("SELECT e.workspaceId, COUNT(e) FROM EnvironmentEntity e WHERE e.deletedAt IS NULL AND e.workspaceId IN :ids GROUP BY e.workspaceId", Object[].class)
            .setParameter("ids", workspaceIds)
            .getResultStream()
            .collect(Collectors.toMap(row -> (String) row[0], row -> (Long) row[1]));
    }

    /**
     * Moves the soft-deleted environments of a workspace to the default workspace, before the workspace is deleted.
     */
    public void releaseDeleted(String workspaceId)
    {
        getEntityManager()
            .createQuery("UPDATE EnvironmentEntity SET workspaceId = NULL WHERE workspaceId = :workspaceId AND deletedAt IS NOT NULL")
            .setParameter("workspaceId", workspaceId)
            .executeUpdate();
    }

    /**
     * @param workspaceId {@code null} for the default workspace
     */
    public List<String> findVisibleIds(String workspaceId)
    {
        if (workspaceId == null)
            return getEntityManager()
                .createQuery("SELECT id FROM EnvironmentEntity WHERE deletedAt IS NULL AND workspaceId IS NULL", String.class)
                .getResultList();
        return getEntityManager()
            .createQuery("SELECT id FROM EnvironmentEntity WHERE deletedAt IS NULL AND workspaceId = :workspaceId", String.class)
            .setParameter("workspaceId", workspaceId)
            .getResultList();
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
