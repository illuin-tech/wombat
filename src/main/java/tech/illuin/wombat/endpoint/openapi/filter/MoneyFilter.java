package tech.illuin.wombat.endpoint.openapi.filter;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.media.Schema;

import java.util.List;
import java.util.Map;

/**
 * Describes {@link tech.illuin.wombat.core.evaluation.cost.commons.Money} as Jackson serves it: an amount per ISO 4217
 * currency code, not the record the scanner sees.
 */
@OpenApiFilter(stages = OpenApiFilter.RunStage.BUILD)
public class MoneyFilter implements OASFilter
{
    @Override
    public void filterOpenAPI(OpenAPI openAPI)
    {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null)
            return;

        Schema money = openAPI.getComponents().getSchemas().get("Money");
        if (money != null)
        {
            money.setType(List.of(Schema.SchemaType.OBJECT));
            money.setProperties(null);
            money.setAdditionalPropertiesSchema(OASFactory.createSchema().type(List.of(Schema.SchemaType.NUMBER)));
            money.setDescription("An amount per ISO 4217 currency code, never converted; empty when nothing was priced");
            money.setExamples(List.of(Map.of("EUR", 12.5, "USD", 3.0)));
        }
    }
}
