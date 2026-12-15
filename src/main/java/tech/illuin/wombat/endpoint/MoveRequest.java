package tech.illuin.wombat.endpoint;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Environments and simulations to move together from the request's workspace to another.
 *
 * @param to           the workspace they go to, the default one when null
 * @param environments none when absent
 * @param simulations  none when absent
 */
public record MoveRequest(
    @JsonProperty("to") String to,
    @JsonProperty("environments") List<@NotBlank String> environments,
    @JsonProperty("simulations") List<@NotBlank String> simulations
) {
    public MoveRequest
    {
        environments = environments == null ? List.of() : environments;
        simulations = simulations == null ? List.of() : simulations;
    }
}
