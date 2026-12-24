package tech.illuin.wombat.engine.secret;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import tech.illuin.wombat.engine.module.registry.schema.DefaultSchemaRegistry;

/** Only takes the keys an asset form accepts: a secret under another one could not be picked there. */
public record SecretCreateRequest(
    @NotBlank @Pattern(regexp = DefaultSchemaRegistry.SECRET_KEY_PATTERN) @JsonProperty("key") @Schema(required = true) String key,
    @NotBlank @JsonProperty("value") @Schema(required = true, writeOnly = true) String value
) {
    @Override
    public String toString()
    {
        return "SecretCreateRequest[redacted]";
    }
}
