package tech.illuin.wombat.engine.context.environment.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentFilter;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;

import java.util.ArrayList;
import java.util.HashMap;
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
     * @return the visible environments matching the filter, by name then id
     */
    public Page<EnvironmentEntity> findVisible(EnvironmentFilter filter, Slice slice)
    {
        List<String> where = new ArrayList<>(List.of("e.deletedAt IS NULL"));
        Map<String, Object> parameters = new HashMap<>();
        if (filter.query() != null)
        {
            where.add("(LOWER(e.id) LIKE :query ESCAPE '!' OR LOWER(e.name) LIKE :query ESCAPE '!' OR LOWER(e.description) LIKE :query ESCAPE '!')");
            parameters.put("query", contains(filter.query()));
        }
        if (!filter.statuses().isEmpty())
        {
            where.add(filter.statuses().stream()
                .map(EnvironmentRepository::condition)
                .collect(Collectors.joining(" OR ", "(", ")")));
            if (filter.statuses().contains(EnvironmentFilter.Status.PROVISIONED))
                parameters.put("provisioned", true);
        }
        return this.findPage(String.join(" AND ", where), parameters, "LOWER(e.name), e.id", slice);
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

    private static String condition(EnvironmentFilter.Status status)
    {
        return switch (status)
        {
            case ACTIVE -> "e.disabledAt IS NULL";
            case DISABLED -> "e.disabledAt IS NOT NULL";
            case PROVISIONED -> "e.provisioned = :provisioned";
        };
    }
}
