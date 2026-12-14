package tech.illuin.wombat.engine.simulation.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;

import java.util.Map;

@ApplicationScoped
public class SimulationRepository extends Repository<SimulationEntity, String>
{
    public SimulationRepository()
    {
        super(SimulationEntity.class);
    }

    /**
     * @param query only the simulations whose id, name, description or source environment's name contains it, every
     *              one when null
     * @return the simulations by name then id
     */
    public Page<SimulationEntity> findPage(String query, Slice slice)
    {
        if (query == null || query.isBlank())
            return this.findPage("1 = 1", Map.of(), "e.name, e.id", slice);
        return this.findPage(
            """
            (LOWER(e.id) LIKE :query ESCAPE '!' OR LOWER(e.name) LIKE :query ESCAPE '!' OR LOWER(e.description) LIKE :query ESCAPE '!'
            OR EXISTS (
                SELECT 1 FROM EnvironmentEntity source
                WHERE source.id = e.sourceEnvironmentId AND source.deletedAt IS NULL AND LOWER(source.name) LIKE :query ESCAPE '!'
            ))""",
            Map.of("query", contains(query)),
            "e.name, e.id",
            slice
        );
    }
}
