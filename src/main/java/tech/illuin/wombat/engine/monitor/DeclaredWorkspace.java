package tech.illuin.wombat.engine.monitor;

import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * What a worker tells of a workspace its environments are in, see {@link WorkerDeclaration#workspaces()}.
 *
 * @param description none when absent
 */
@RegisterForReflection
public record DeclaredWorkspace(
    @NotBlank @Size(max = 255) String name,
    @Size(max = 4096) String description
) {}
