package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Splits an asset's definition into the three parts it is stored as, and assembles them back:
 * <ul>
 *     <li>its profile, the {@code profile} field of the definition, kept in {@code asset_profile_history};</li>
 *     <li>its configuration, the fields of the definition its {@link Asset#configuration()} is derived from, kept in
 *     {@code asset_configuration_history};</li>
 *     <li>the rest, its base, kept in {@code assets}.</li>
 * </ul>
 * A configuration's JSON properties are named after the asset fields it is derived from, which is how they are told
 * apart: a split is checked by assembling it back, and one that does not give the asset back is a module error. An
 * asset whose module is missing tells no configuration: its configuration fields stay in its base.
 */
@ApplicationScoped
public class AssetDefinitions
{
    private static final String PROFILE = "profile";

    /* The mapper assets are stored with, which reads a definition back as the asset it is */
    private final JsonMapper mapper;

    public AssetDefinitions(JsonMapper mapper)
    {
        this.mapper = mapper;
    }

    /**
     * For the entities, which assemble their asset when loaded and split it when persisted, outside of injection.
     */
    public static AssetDefinitions current()
    {
        return Arc.container().instance(AssetDefinitions.class).get();
    }

    /**
     * @throws IllegalStateException when the definition cannot be written, or its parts do not give the asset back
     */
    public Parts split(Asset asset)
    {
        ObjectNode base = this.definition(asset);
        JsonNode profile = base.remove(PROFILE);
        ObjectNode configuration = null;
        List<String> fields = asset instanceof UnrecognizedAsset ? List.of() : this.configurationFields(asset.configuration());
        if (!fields.isEmpty())
        {
            configuration = this.mapper.createObjectNode();
            for (String field : fields)
            {
                if (!base.has(field))
                    throw misnamed(asset);
                configuration.set(field, base.remove(field));
            }
        }
        Parts parts = new Parts(
            base.toString(),
            profile == null || profile.isNull() ? null : profile.toString(),
            configuration == null ? null : configuration.toString()
        );
        this.check(asset, parts);
        return parts;
    }

    /**
     * @param profile       the profile, as written in a definition, none when {@code null}
     * @param configuration the configuration fields, none when {@code null}
     * @return the asset the parts make, an {@link UnrecognizedAsset} when its module is missing
     * @throws IllegalStateException when a part is not JSON
     */
    public Asset assemble(String base, String profile, String configuration)
    {
        ObjectNode definition = this.assembleTree(base, profile, configuration);
        try {
            Asset asset = this.mapper.treeToValue(definition, Asset.class);
            if (asset instanceof UnrecognizedAsset unrecognized && unrecognized.rawJson() == null)
                return new UnrecognizedAsset(unrecognized.identity(), definition.toString());
            return asset;
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to read an asset definition: " + e.getOriginalMessage(), e);
        }
    }

    /**
     * @return the configuration fields {@code base} still holds, as {@link #split(Asset)} would take them out of the
     *         asset the base makes; none when it holds none, makes no asset, or one with no configuration
     */
    public String configurationOf(String base)
    {
        Asset asset = this.assemble(base, null, null);
        if (asset instanceof UnrecognizedAsset)
            return null;
        List<String> fields = this.configurationFields(asset.configuration());
        ObjectNode definition = this.assembleTree(base, null, null);
        if (fields.stream().noneMatch(definition::has))
            return null;
        ObjectNode configuration = this.mapper.createObjectNode();
        for (String field : fields)
            configuration.set(field, definition.has(field) ? definition.get(field) : this.mapper.nullNode());
        return configuration.toString();
    }

    private ObjectNode assembleTree(String base, String profile, String configuration)
    {
        ObjectNode definition = this.readObject(base);
        if (profile != null)
            definition.set(PROFILE, this.read(profile));
        if (configuration != null)
            definition.setAll(this.readObject(configuration));
        return definition;
    }

    /* The configuration's own property names, which are those of the asset fields it is derived from */
    private List<String> configurationFields(AssetConfiguration configuration)
    {
        if (configuration == null || configuration == AssetConfiguration.NONE)
            return List.of();
        JsonNode node = this.mapper.valueToTree(configuration);
        List<String> fields = new ArrayList<>();
        node.fieldNames().forEachRemaining(fields::add);
        return fields;
    }

    /* An asset whose module is missing is kept as written: its raw text, not its fields, makes it */
    private void check(Asset asset, Parts parts)
    {
        if (asset instanceof UnrecognizedAsset)
            return;
        Asset assembled = this.assemble(parts.base(), parts.profile(), parts.configuration());
        if (!Objects.equals(assembled, asset))
            throw misnamed(asset);
    }

    private static IllegalStateException misnamed(Asset asset)
    {
        return new IllegalStateException(
            "Asset " + asset.identity().id() + " cannot be stored in parts: its configuration " + asset.configuration().getClass().getSimpleName()
            + " must name its properties after the asset fields it is derived from"
        );
    }

    private ObjectNode definition(Asset asset)
    {
        if (asset instanceof UnrecognizedAsset unrecognized && unrecognized.rawJson() != null)
            return this.readObject(unrecognized.rawJson());
        return this.mapper.valueToTree(asset);
    }

    private ObjectNode readObject(String json)
    {
        JsonNode node = this.read(json);
        if (!(node instanceof ObjectNode object))
            throw new IllegalStateException("An asset definition is not a JSON object: " + json);
        return object;
    }

    private JsonNode read(String json)
    {
        try {
            return this.mapper.readTree(json);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to read an asset definition: " + e.getOriginalMessage(), e);
        }
    }

    /**
     * @param base          the definition without its profile and configuration fields
     * @param profile       the profile, {@code null} when the definition has none
     * @param configuration the configuration fields, {@code null} when the asset has no configuration
     */
    public record Parts(String base, String profile, String configuration) {}
}
