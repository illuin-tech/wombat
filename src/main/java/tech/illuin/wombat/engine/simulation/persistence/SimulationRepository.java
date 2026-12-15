package tech.illuin.wombat.engine.simulation.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.util.Collection;
import java.util.Map;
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
}
