package tech.illuin.wombat.engine.workspace.persistence;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.util.Collection;
import java.util.List;

@ApplicationScoped
public class WorkspaceRepository extends Repository<WorkspaceEntity, String>
{
    public WorkspaceRepository()
    {
        super(WorkspaceEntity.class);
    }

    /**
     * @param only  the workspaces to list from, every one when null
     * @param query only the workspaces whose id, name or description contains it, every one when null
     * @return the workspaces by name then id
     */
    public Page<WorkspaceEntity> findPage(Collection<String> only, String query, Slice slice)
    {
        if (only != null && only.isEmpty())
            return new Page<>(List.of(), 0);
        Where where = new Where()
            .and("e.id IN :only", "only", only)
            .contains(query, "e.id", "e.name", "e.description");
        return this.findPage(where, "LOWER(e.name), e.id", slice);
    }
}
