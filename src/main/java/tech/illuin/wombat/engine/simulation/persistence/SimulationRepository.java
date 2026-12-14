package tech.illuin.wombat.engine.simulation.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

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
        Where where = new Where()
            .join("LEFT JOIN EnvironmentEntity source ON source.id = e.sourceEnvironmentId AND source.deletedAt IS NULL")
            .contains(query, "e.id", "e.name", "e.description", "source.name");
        return this.findPage(where, "e.name, e.id", slice);
    }
}
