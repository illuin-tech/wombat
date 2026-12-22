package tech.illuin.wombat.engine.context.asset;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.module.settings.SettingsDefaults;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.util.NameTransformer;

import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reads and writes an {@link Asset} as {@code {id, environmentId, type, profile, settings}}: its type names the module
 * whose profile and settings classes read the last two, which Jackson cannot do from annotations alone.
 * <p>
 * An asset whose module is missing is read as an {@link UnrecognizedAsset}, which keeps its JSON and is written back as is.
 * Other unknown keys are ignored, as elsewhere in the app, but those naming a setting: out of their block, they would be
 * dropped without a word.
 */
public final class AssetJson extends SimpleModule
{
    public AssetJson(Collection<WombatModule> modules)
    {
        super("asset-json");
        Map<String, WombatModule> byType = modules.stream()
            .filter(module -> module.profileClass().isPresent())
            .collect(Collectors.toMap(module -> module.type().name(), Function.identity(), (first, second) -> first));
        this.addDeserializer(Asset.class, new Reader(byType));
        this.addSerializer(Asset.class, new Writer());
    }

    private static Set<String> keys(Class<?> type)
    {
        if (!type.isRecord())
            return Set.of();
        return Arrays.stream(type.getRecordComponents())
            .map(component -> normalized(component.getName()))
            .collect(Collectors.toSet());
    }

    /* camelCase in JSON, kebab-case in YAML */
    private static String normalized(String key)
    {
        return key.replace("-", "").toLowerCase(Locale.ROOT);
    }

    private static final class Reader extends ValueDeserializer<Asset>
    {
        private final Map<String, WombatModule> modules;

        Reader(Map<String, WombatModule> modules)
        {
            this.modules = modules;
        }

        @Override
        public Asset deserialize(JsonParser parser, DeserializationContext context)
        {
            JsonNode tree = context.readTree(parser);
            if (!(tree instanceof ObjectNode node))
                return context.reportInputMismatch(Asset.class, "An asset is an object, not %s", tree.getNodeType());
            JsonNode definition = node.deepCopy();

            JsonNode profile = node.remove("profile");
            JsonNode settings = node.remove("settings");
            AssetIdentity identity = context.readTreeAsValue(node, AssetIdentity.class);
            WombatModule module = this.modules.get(identity.assetType());
            /* Kept whole, its module alone telling which keys it takes */
            if (module == null)
                return UnrecognizedAsset.of(identity, definition);
            Set<String> settingKeys = module.settingsClass().map(AssetJson::keys).orElse(Set.of());
            for (String key : node.propertyNames())
            {
                if (settingKeys.contains(normalized(key)))
                    return context.reportInputMismatch(Asset.class, "Property '%s' of asset %s is a setting: settings go under 'settings'", key, identity.id());
            }
            if (profile == null || profile.isNull())
                return context.reportInputMismatch(Asset.class, "Asset %s declares no profile", identity.id());

            return new Asset(
                identity,
                (AssetType) module.type(),
                context.readTreeAsValue(profile, module.profileClass().orElseThrow()),
                this.settings(module, identity, settings, context)
            );
        }

        private Settings settings(WombatModule module, AssetIdentity identity, JsonNode settings, DeserializationContext context)
        {
            /* Ignored, as the app ignores unknown properties */
            if (module.settingsClass().isEmpty())
                return Settings.NONE;
            JsonNode given = settings == null || settings.isNull() ? context.getNodeFactory().objectNode() : settings;
            if (given instanceof ObjectNode own && context.getAttribute(SettingsDefaults.Completion.class) instanceof SettingsDefaults.Completion defaults)
                defaults.complete(module.type().name(), own);
            return context.readTreeAsValue(given, module.settingsClass().get());
        }
    }

    private static class Writer extends ValueSerializer<Asset>
    {
        @Override
        public void serialize(Asset asset, JsonGenerator generator, SerializationContext context)
        {
            generator.writeStartObject(asset);
            this.writeProperties(asset, generator, context);
            generator.writeEndObject();
        }

        /* Within an object holding the asset's properties along with others, e.g. the API's view of an asset */
        @Override
        public ValueSerializer<Asset> unwrappingSerializer(NameTransformer unwrapper)
        {
            return new Unwrapping();
        }

        void writeProperties(Asset asset, JsonGenerator generator, SerializationContext context)
        {
            JsonNode definition = UnrecognizedAsset.definition(asset).orElse(null);
            if (definition != null)
            {
                for (Map.Entry<String, JsonNode> entry : definition.properties())
                {
                    generator.writeName(entry.getKey());
                    generator.writeTree(entry.getValue());
                }
                return;
            }
            for (Map.Entry<String, JsonNode> entry : context.<JsonNode>valueToTree(asset.identity()).properties())
            {
                generator.writeName(entry.getKey());
                generator.writeTree(entry.getValue());
            }
            generator.writeName("profile");
            context.writeValue(generator, asset.profile());
            if (asset.settings() != Settings.NONE)
            {
                generator.writeName("settings");
                context.writeValue(generator, asset.settings());
            }
        }
    }

    private static final class Unwrapping extends Writer
    {
        @Override
        public boolean isUnwrappingSerializer()
        {
            return true;
        }

        @Override
        public void serialize(Asset asset, JsonGenerator generator, SerializationContext context)
        {
            this.writeProperties(asset, generator, context);
        }
    }
}
