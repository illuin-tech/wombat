package tech.illuin.wombat.engine.workspace.model;

import tech.illuin.wombat.engine.workspace.persistence.WorkspaceEntity;

import java.time.Instant;

/**
 * A workspace, with how many environments and simulations it holds.
 */
public record WorkspaceInfo(
    String id,
    String name,
    String description,
    String icon,
    long environmentCount,
    long simulationCount,
    Instant createdAt,
    Instant updatedAt
) {
    public static WorkspaceInfo from(WorkspaceEntity entity, long environmentCount, long simulationCount)
    {
        return new WorkspaceInfo(
            entity.id, entity.name, entity.description, entity.icon, environmentCount, simulationCount, entity.createdAt, entity.updatedAt
        );
    }
}
