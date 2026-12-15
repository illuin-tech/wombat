package tech.illuin.wombat.endpoint;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.util.List;

/**
 * Environments or simulations to move from the request's workspace to another.
 *
 * @param to the workspace they go to, the default one when null
 */
public record MoveRequest(
    @JsonProperty("to") String to,
    @NotEmpty @JsonProperty("ids") @Schema(required = true) List<@NotBlank String> ids
) {}
