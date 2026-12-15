package tech.illuin.wombat.engine.monitor;

import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.engine.context.SlugHelper;

import java.util.List;

/**
 * An environment as the monitored-environments file and the workers declare it.
 *
 * @param id        the key it is declared under
 * @param workspace the workspace it belongs to, the default one when absent; created when missing
 */
@RegisterForReflection
public record MonitoredEnvironment(
    @NotBlank String id,
    @Size(max = SlugHelper.MAX_LENGTH) @Pattern(regexp = SlugHelper.PATTERN, message = SlugHelper.MESSAGE) String workspace,
    List<@Valid @NotNull Asset> assets
) {}
