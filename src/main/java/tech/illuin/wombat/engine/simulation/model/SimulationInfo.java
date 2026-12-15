package tech.illuin.wombat.engine.simulation.model;

import tech.illuin.wombat.engine.simulation.SimulationPeriod;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.simulation.persistence.SimulationEntity;

import java.time.Instant;
import java.util.List;

/**
 * @param workspaceId           {@code null} in the default workspace
 * @param sourceEnvironmentName {@code null} without a source environment, or once it was deleted
 */
public record SimulationInfo(
    String id,
    String workspaceId,
    String name,
    String description,
    String notes,
    SimulationPeriod referenceWindow,
    String sourceEnvironmentId,
    String sourceEnvironmentName,
    Instant createdAt,
    Instant updatedAt,
    List<SimulationAssetInfo> assets
) {
    /**
     * @param sourceEnvironment {@code null} without a source environment, or once it was deleted
     */
    public static SimulationInfo from(SimulationEntity entity, EnvironmentEntity sourceEnvironment, List<SimulationAssetInfo> assets)
    {
        return new SimulationInfo(
            entity.id, entity.workspaceId, entity.name, entity.description, entity.notes, entity.referenceWindow, entity.sourceEnvironmentId,
            sourceEnvironment == null ? null : sourceEnvironment.name,
            entity.createdAt, entity.updatedAt, assets
        );
    }
}
