package tech.illuin.wombat.endpoint.openapi.filter;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.media.Schema;

import java.util.List;
import java.util.Map;

/**
 * Describes the terms ({@code ModelProviderId}, {@code ModelId}, {@code ServerProviderId}, {@code CloudInstanceId}) and
 * their vocabularies as Jackson serves them: a string written {@code vocabulary:key}, or the vocabulary's prefix, not
 * the record the scanner sees.
 */
@OpenApiFilter(stages = OpenApiFilter.RunStage.BUILD)
public class TermFilter implements OASFilter
{
    private static final Map<String, String> EXAMPLES = Map.of(
        "ModelProviderId", "anthropic",
        "ModelId", "hf:Qwen/Qwen3-32B",
        "ServerProviderId", "aws",
        "CloudInstanceId", "m5.xlarge",
        "Term", "ecologits:anthropic",
        "Vocabulary", "ecologits"
    );

    @Override
    public void filterOpenAPI(OpenAPI openAPI)
    {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null)
            return;

        EXAMPLES.forEach((name, example) -> {
            Schema externalClassSchema = openAPI.getComponents().getSchemas().get(name);
            if (externalClassSchema != null)
            {
                externalClassSchema.setType(List.of(Schema.SchemaType.STRING));
                externalClassSchema.setProperties(null);
                externalClassSchema.setExamples(List.of(example));
            }
        });
    }
}
