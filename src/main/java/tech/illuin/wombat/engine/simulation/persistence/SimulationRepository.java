package tech.illuin.wombat.engine.simulation.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@ApplicationScoped
public class SimulationRepository extends Repository<SimulationEntity, String>
{
    public SimulationRepository()
    {
        super(SimulationEntity.class);
    }

    /**
     * @param workspaceId {@code null} for the default workspace
     * @param query       only the simulations whose id, name, description or source environment's name contains it,
     *                    every one when null
     * @return the simulations of the workspace by name then id
     */
    public Page<SimulationEntity> findPage(String workspaceId, String query, Slice slice)
    {
        Where where = new Where()
            .inWorkspace(workspaceId)
            .join("LEFT JOIN EnvironmentEntity source ON source.id = e.sourceEnvironmentId AND source.deletedAt IS NULL")
            .contains(query, "e.id", "e.name", "e.description", "source.name");
        return this.findPage(where, "e.name, e.id", slice);
    }

    /**
     * @return the number of simulations per workspace id; workspaces without any are absent
     */
    public Map<String, Long> countByWorkspace(Collection<String> workspaceIds)
    {
        if (workspaceIds.isEmpty())
            return Map.of();
        return getEntityManager()
            .createQuery("SELECT e.workspaceId, COUNT(e) FROM SimulationEntity e WHERE e.workspaceId IN :ids GROUP BY e.workspaceId", Object[].class)
            .setParameter("ids", workspaceIds)
            .getResultStream()
            .collect(Collectors.toMap(row -> (String) row[0], row -> (Long) row[1]));
    }

    /**
     * The links touching these simulations or environments: from each simulation to its source environment, and to the
     * environment of each source of its copies. Deleted environments and assets link nothing.
     */
    public Set<SimulationLink> links(Collection<String> simulationIds, Collection<String> environmentIds)
    {
        Set<SimulationLink> links = new HashSet<>();
        for (String query : List.of(
            "SELECT s.id, s.workspaceId, e.id, e.workspaceId FROM SimulationEntity s, EnvironmentEntity e"
                + " WHERE e.id = s.sourceEnvironmentId AND e.deletedAt IS NULL AND (s.id IN :simulations OR e.id IN :environments)",
            "SELECT s.id, s.workspaceId, e.id, e.workspaceId FROM SimulationAssetEntity c, SimulationEntity s, AssetEntity a, EnvironmentEntity e"
                + " WHERE s.id = c.simulationId AND a.id = c.sourceAssetId AND e.id = a.environmentId AND a.deletedAt IS NULL AND e.deletedAt IS NULL"
                + " AND (s.id IN :simulations OR e.id IN :environments)"
        ))
            getEntityManager().createQuery(query, Object[].class)
                .setParameter("simulations", nonEmpty(simulationIds))
                .setParameter("environments", nonEmpty(environmentIds))
                .getResultStream()
                .forEach(row -> links.add(new SimulationLink((String) row[0], (String) row[1], (String) row[2], (String) row[3])));
        return links;
    }

    /** Makes these simulations stop copying from the environment: they keep their copies, which no longer follow it. */
    public void unlink(Collection<String> simulationIds, String environmentId)
    {
        getEntityManager()
            .createQuery("UPDATE SimulationEntity SET sourceEnvironmentId = NULL WHERE id IN :simulations AND sourceEnvironmentId = :environment")
            .setParameter("simulations", simulationIds)
            .setParameter("environment", environmentId)
            .executeUpdate();
        getEntityManager()
            .createQuery(
                "UPDATE SimulationAssetEntity SET sourceAssetId = NULL, sourceEnvironmentId = NULL, syncedAt = NULL"
                    + " WHERE simulationId IN :simulations AND sourceAssetId IN (SELECT a.id FROM AssetEntity a WHERE a.environmentId = :environment)"
            )
            .setParameter("simulations", simulationIds)
            .setParameter("environment", environmentId)
            .executeUpdate();
    }

    /* An empty IN list is invalid SQL on some databases; ids are never blank, so this one matches nothing */
    private static Collection<String> nonEmpty(Collection<String> ids)
    {
        return ids.isEmpty() ? List.of("") : ids;
    }
}
