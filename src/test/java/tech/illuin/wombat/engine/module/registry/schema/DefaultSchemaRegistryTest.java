package tech.illuin.wombat.engine.module.registry.schema;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import com.github.curiousoddman.rgxgen.RgxGen;
import com.networknt.schema.Error;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.engine.module.library.kubernetes_simulated.KubernetesSimulatedModule;
import tech.illuin.wombat.engine.module.registry.ModuleMetadata;
import tech.illuin.wombat.engine.module.registry.ModuleRegistry;
import tech.illuin.wombat.engine.term.TermFormat;

import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class DefaultSchemaRegistryTest
{
    private static final SchemaRegistry VALIDATORS = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);

    @Inject AssetSchemaRegistry schemaRegistry;
    @Inject ModuleRegistry moduleRegistry;
    @Inject ObjectMapper objectMapper;
    @Inject Validator validator;

    @Test
    void getSchema_generatesAndCachesSchemaForRegisteredModule()
    {
        KubernetesSimulatedModule module = new KubernetesSimulatedModule();
        moduleRegistry.getModule(module.type().name()).orElseThrow();

        JsonNode schema = schemaRegistry.getSchema(module.type()).orElseThrow();

        assertTrue(schema.has("$schema"));
        assertTrue(schema.path("properties").has("profile"));
        assertSame(schema, schemaRegistry.getSchema(module.type()).orElseThrow());
    }

    @Test
    void getSchema_returnsEmptyForUnregisteredType()
    {
        AssetType unregisteredType = AssetType.of("tech.illuin", "wombat-module", "nonexistent",
            tech.illuin.wombat.core.asset.type.ActivityRegime.MODELED, ServiceFamily.KUBERNETES_CONTAINER);
        assertTrue(schemaRegistry.getSchema(unregisteredType).isEmpty());
    }

    @Test
    void getSchema_leavesOutIdentity_andRequiresSettingsWithRequiredProperties()
    {
        JsonNode schema = schemaRegistry.getSchema(module("llm-anthropic").type()).orElseThrow();

        assertFalse(schema.has("allOf"));
        for (String identity : List.of("id", "environmentId", "type"))
            assertFalse(schema.path("properties").has(identity), identity);
        assertEquals("secret-key", schema.at("/properties/settings/properties/adminKey/format").asText());
        assertEquals("https://api.anthropic.com", schema.at("/properties/settings/properties/apiUrl/default").asText());
        assertTrue(schema.at("/properties/settings/properties/adminKey/description").asText().startsWith("Secret holding"));
        assertTrue(schema.at("/properties/settings/required").toString().contains("adminKey"));
        assertEquals("[\"settings\",\"profile\"]", schema.path("required").toString());
    }

    @Test
    void getSchema_startsANewAssetFromItsModuleSettings()
    {
        JsonNode schema = schemaRegistry.getSchema(module("llm-openrouter").type()).orElseThrow();

        assertEquals("http://localhost:0/openrouter", schema.at("/properties/settings/properties/apiUrl/default").asText());
        assertTrue(schema.at("/properties/settings/properties/proxyUrl/default").isMissingNode());
    }

    @Test
    void getSchema_listsPropertiesInDeclarationOrder_withProfileLast()
    {
        JsonNode anthropic = schemaRegistry.getSchema(module("llm-anthropic").type()).orElseThrow();
        assertEquals(List.of("settings", "profile"), propertyNames(anthropic));
        assertEquals(List.of("apiUrl", "proxyUrl", "adminKey"), propertyNames(anthropic.at("/properties/settings")));
        assertEquals(
            List.of("provider", "instanceType", "location", "lifespan", "nodeCount", "zoneId", "scenarios"),
            propertyNames(schemaRegistry.getSchema(module("kubernetes-static").type()).orElseThrow().at("/properties/profile"))
        );

        for (ModuleMetadata module : moduleRegistry.listModules())
        {
            /* A family module defines no asset, hence no schema */
            if (module.kind() == ModuleMetadata.Kind.family)
            {
                assertTrue(schemaRegistry.getSchema(module.type()).isEmpty(), module.type().name());
                continue;
            }
            List<String> names = propertyNames(schemaRegistry.getSchema(module.type()).orElseThrow());
            if (names.contains("profile"))
                assertEquals("profile", names.getLast(), module.type().name());
        }
    }

    private static List<String> propertyNames(JsonNode schema)
    {
        List<String> names = new java.util.ArrayList<>();
        names.addAll(schema.path("properties").propertyNames());
        return names;
    }

    @Test
    void getSchema_describesScenariosAsDiscriminatedUnion()
    {
        JsonNode items = schemaRegistry.getSchema(module("kubernetes-static").type()).orElseThrow()
            .at("/properties/profile/properties/scenarios/items");
        JsonNode scenarios = items.path("oneOf");

        assertFalse(items.has("anyOf"));
        assertEquals(
            List.of("constant", "user_activity", "batch_activity"),
            Stream.of(0, 1, 2).map(i -> scenarios.get(i).at("/properties/type/const").asText()).toList()
        );
        assertEquals(
            List.of("Constant", "User activity", "Batch activity"),
            Stream.of(0, 1, 2).map(i -> scenarios.get(i).path("title").asText()).toList()
        );
        assertEquals("user_activity", scenarios.get(1).at("/properties/type/default").asText());
        assertEquals("constant", items.at("/default/type").asText());
        assertEquals("bell", scenarios.get(1).at("/properties/curve/default").asText());
    }

    @Test
    void getSchema_keepsSyntaxOfPatternedStrings()
    {
        JsonNode lifespan = schemaRegistry.getSchema(module("kubernetes-static").type()).orElseThrow()
            .at("/properties/profile/properties/lifespan");

        assertEquals(
            "Expected operational lifespan of the hardware — duration as an amount and a unit suffix: h (hours), d (days), m (months), y (years), e.g. 5y; a bare amount is in hours",
            lifespan.path("description").asText()
        );
    }

    /** Any term is accepted: the form finds the known ones through api/terms, by the property's format */
    @Test
    void getSchema_describesTermsByTheirFormat()
    {
        JsonNode profile = schemaRegistry.getSchema(module("llm-prometheus").type()).orElseThrow().at("/properties/profile/properties");
        assertEquals(TermFormat.MODEL_PROVIDER_ID.format(), profile.at("/provider/format").asText());
        assertEquals(TermFormat.MODEL_ID.format(), profile.at("/model/format").asText());
        assertFalse(profile.path("provider").has("enum"));
        assertFalse(profile.path("provider").has("examples"));

        JsonNode cloud = schemaRegistry.getSchema(module("kubernetes-static").type()).orElseThrow().at("/properties/profile/properties");
        assertEquals(TermFormat.SERVER_PROVIDER_ID.format(), cloud.at("/provider/format").asText());
        assertEquals(TermFormat.CLOUD_INSTANCE_ID.format(), cloud.at("/instanceType/format").asText());
    }

    /**
     * The sample of each creatable module's properties, derived from its schema, must satisfy the schema, be accepted
     * by the asset class, and the asset must serialize back into properties that satisfy the schema. A sample rejected
     * by the asset class tells a constraint of the class missing from its schema.
     */
    @TestFactory
    Stream<DynamicTest> getSchema_matchesPropertiesAcceptedByAssetClass()
    {
        return moduleRegistry.listModules().stream()
            .filter(ModuleMetadata::creatable)
            .map(module -> DynamicTest.dynamicTest(module.type().localName(), () -> {
                JsonNode definition = schemaRegistry.getSchema(module.type()).orElseThrow();
                var schema = VALIDATORS.getSchema(definition);
                ObjectNode properties = (ObjectNode) sample(definition, definition);

                List<Error> errors = schema.validate(properties);
                assertTrue(errors.isEmpty(), () -> "Sample rejected by the schema: " + errors);

                ObjectNode withIdentity = properties.deepCopy()
                    .put("id", "sample")
                    .put("environmentId", "sample-env")
                    .put("type", module.type().name());
                Asset asset = objectMapper.treeToValue(withIdentity, Asset.class);
                assertTrue(validator.validate(asset).isEmpty(), () -> "Sample rejected by the asset class: " + validator.validate(asset));

                /* Optional properties are served as null, which reads the same as an absent property */
                ObjectNode served = withoutNulls(objectMapper.valueToTree(asset));
                served.remove(List.of("id", "environmentId", "type"));
                List<Error> servedErrors = schema.validate(served);
                assertTrue(servedErrors.isEmpty(), () -> "Serialized asset rejected by the schema: " + servedErrors);
            }));
    }

    private static <T extends JsonNode> T withoutNulls(T node)
    {
        if (node instanceof ObjectNode object)
            object.properties().removeIf(entry -> entry.getValue().isNull());
        node.forEach(DefaultSchemaRegistryTest::withoutNulls);
        return node;
    }

    private ModuleMetadata module(String localName)
    {
        return moduleRegistry.listModules().stream()
            .filter(module -> module.type().localName().equals(localName))
            .findFirst()
            .orElseThrow();
    }

    /**
     * @return a value the schema allows: its first branch, its constant, its default or its first enum value, else, by
     *         its type, an object of its required properties only, or a value honouring its bounds
     */
    private static JsonNode sample(JsonNode schema, JsonNode root)
    {
        if (schema.has("$ref"))
            return sample(root.at(schema.get("$ref").asText().substring(1)), root);
        /* A branch rather than the default: the default of a discriminated union only holds its discriminator */
        if (schema.has("oneOf"))
            return sample(schema.get("oneOf").get(0), root);
        if (schema.has("const"))
            return schema.get("const");
        if (schema.has("default"))
            return schema.get("default");
        if (schema.has("enum"))
            return schema.get("enum").get(0);

        return switch (schema.path("type").asText("object"))
        {
            case "object" -> {
                ObjectNode object = JsonNodeFactory.instance.objectNode();
                schema.path("required").forEach(name -> object.set(name.asText(), sample(schema.at("/properties/" + name.asText()), root)));
                yield object;
            }
            case "array" -> {
                ArrayNode array = JsonNodeFactory.instance.arrayNode();
                for (int i = 0 ; i < schema.path("minItems").asInt(0) ; i++)
                    array.add(sample(schema.path("items"), root));
                yield array;
            }
            case "integer", "number" -> JsonNodeFactory.instance.numberNode(
                schema.has("minimum") ? schema.get("minimum").asLong() : schema.path("exclusiveMinimum").asLong(0) + 1
            );
            case "boolean" -> JsonNodeFactory.instance.booleanNode(false);
            default -> JsonNodeFactory.instance.textNode(sampleString(schema));
        };
    }

    /* A string honouring the pattern, generated from it unless a readable one matches, e.g. a lifetime */
    private static String sampleString(JsonNode schema)
    {
        if (!schema.has("pattern"))
            return "sample";
        String pattern = schema.get("pattern").asText();
        return Stream.of("sample", "5y", "30s")
            .filter(candidate -> Pattern.compile(pattern).matcher(candidate).find())
            .findFirst()
            .orElseGet(() -> RgxGen.parse(pattern).generate(new Random(0)));
    }
}
