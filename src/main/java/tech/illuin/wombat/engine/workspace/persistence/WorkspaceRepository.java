package tech.illuin.wombat.engine.workspace.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

@ApplicationScoped
public class WorkspaceRepository extends Repository<WorkspaceEntity, String>
{
    public WorkspaceRepository()
    {
        super(WorkspaceEntity.class);
    }

    /**
     * @param query only the workspaces whose id, name or description contains it, every one when null
     * @return the workspaces by name then id
     */
    public Page<WorkspaceEntity> findPage(String query, Slice slice)
    {
        Where where = new Where().contains(query, "e.id", "e.name", "e.description");
        return this.findPage(where, "LOWER(e.name), e.id", slice);
    }
}
