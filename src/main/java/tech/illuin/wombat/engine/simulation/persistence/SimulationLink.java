package tech.illuin.wombat.engine.simulation.persistence;

import java.util.Collection;
import java.util.Objects;

/**
 * A simulation copying from an environment: as its source environment, or through an asset copied from one.
 *
 * @param simulationWorkspaceId  {@code null} for the default workspace
 * @param environmentWorkspaceId {@code null} for the default workspace
 */
public record SimulationLink(String simulationId, String simulationWorkspaceId, String environmentId, String environmentWorkspaceId)
{
    /**
     * @param to {@code null} for the default workspace
     * @return whether its ends sit in different workspaces once those simulations and environments are in {@code to}
     */
    public boolean crossesAfter(Collection<String> simulationIds, Collection<String> environmentIds, String to)
    {
        String simulation = simulationIds.contains(this.simulationId) ? to : this.simulationWorkspaceId;
        String environment = environmentIds.contains(this.environmentId) ? to : this.environmentWorkspaceId;
        return !Objects.equals(simulation, environment);
    }

    @Override
    public String toString()
    {
        return "simulation " + this.simulationId + " copies from environment " + this.environmentId;
    }
}
