package tech.illuin.wombat.endpoint.openapi.filter;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.media.Schema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Describes a {@link tech.illuin.wombat.core.asset.profile.ProfileOrigin} as Jackson serves it, its description, rather
 * than the interface the scanner sees.
 */
@OpenApiFilter(stages = OpenApiFilter.RunStage.BUILD)
public class ProfileOriginFilter implements OASFilter
{
    @Override
    public void filterOpenAPI(OpenAPI openAPI)
    {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null)
            return;

        Schema externalClassSchema = openAPI.getComponents().getSchemas().get("ProfileOrigin");
        if (externalClassSchema != null)
        {
            externalClassSchema.setType(List.of(Schema.SchemaType.OBJECT));
            externalClassSchema.setDescription("Where the profile the asset was evaluated with comes from: declared, or what the module inferring it read it from");
            Map<String, Schema> properties = new LinkedHashMap<>();
            properties.put("name", string("Identifies the origin, e.g. DECLARED, NODES"));
            properties.put("label", string("A short label, e.g. Inferred from nodes"));
            properties.put("description", string("What the origin says of the profile, in a sentence"));
            externalClassSchema.setProperties(properties);
            externalClassSchema.setRequired(List.of("name", "label", "description"));
        }
    }

    private static Schema string(String description)
    {
        return OASFactory.createSchema().addType(Schema.SchemaType.STRING).description(description);
    }
}
