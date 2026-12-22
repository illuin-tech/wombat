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
 * @param profiles none from a worker that infers none
 */
@RegisterForReflection
public record WorkerDeclaration(
    Map<String, @Valid @NotNull MonitoredEnvironment> environments,
    List<@Valid @NotNull InferredProfileSample> profiles
) {
    public WorkerDeclaration
    {
        environments = environments == null ? Map.of() : environments;
        profiles = profiles == null ? List.of() : profiles;
    }

    public MonitoredEnvironments monitored()
    {
        return new MonitoredEnvironments(this.environments);
    }
}
