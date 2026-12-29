package tech.illuin.wombat.engine.monitor;

import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.engine.context.asset.InferredProfileSample;

import java.util.List;
import java.util.Map;

/**
 * What a worker declares to its aggregator: the environments it samples, and the profile inferred now for each of their
 * assets its module infers, so that a change of an asset arrives along with what is inferred from it.
 *
 * @param profiles   none from a worker that infers none
 * @param workspaces the name and description of the workspaces its environments are in, by id: the aggregator names
 *                   after them those it creates for the declaration, see {@code WorkspaceService#adopt}. None from a
 *                   worker older than them
 */
@RegisterForReflection
public record WorkerDeclaration(
    Map<String, @Valid @NotNull MonitoredEnvironment> environments,
    List<@Valid @NotNull InferredProfileSample> profiles,
    Map<String, @Valid @NotNull DeclaredWorkspace> workspaces
) {
    public WorkerDeclaration
    {
        environments = environments == null ? Map.of() : environments;
        profiles = profiles == null ? List.of() : profiles;
        workspaces = workspaces == null ? Map.of() : workspaces;
    }

    public MonitoredEnvironments monitored()
    {
        return new MonitoredEnvironments(this.environments);
    }
}
