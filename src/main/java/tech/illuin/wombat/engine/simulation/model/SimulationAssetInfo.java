package tech.illuin.wombat.engine.simulation.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.jsontype.TypeSerializer;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.util.NameTransformer;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetEntity;

import java.time.Instant;
import java.util.Map;

/**
 * An asset held by a simulation, its definition unwrapped as an environment's asset's is. It belongs to no
 * environment: the one of its identity is internal, and left out.
 *
 * @param properties the definition, under the identity it is evaluated with
 * @param source     {@code null} for an asset written from scratch
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SimulationAssetInfo(
    @JsonUnwrapped @JsonSerialize(using = WithoutEnvironment.class) Asset properties,
    String simulationId,
    String name,
    String description,
    String notes,
    Source source,
    Instant createdAt,
    Instant updatedAt
) {
    /**
     * @param properties the definition, under the identity it is evaluated with
     * @param status     {@code null} without a source
     */
    public static SimulationAssetInfo from(SimulationAssetEntity entity, Asset properties, SourceStatus status)
    {
        return new SimulationAssetInfo(
            properties,
            entity.simulationId,
            entity.name,
            entity.description,
            entity.notes,
            entity.sourceAssetId == null ? null : new Source(entity.sourceAssetId, entity.sourceEnvironmentId, status, entity.syncedAt),
            entity.createdAt,
            entity.updatedAt
        );
    }

    /**
     * @return whether the asset leaves its profile to be inferred by its module, rather than declaring it
     */
    @JsonProperty("inferredProfile")
    public boolean inferredProfile()
    {
        return this.properties.profile() instanceof InferableProfile;
    }

    /**
     * The asset a definition was copied from.
     *
     * @param environmentId the source's environment, as it was at copy time
     * @param syncedAt      when the definition was last taken from the source
     */
    public record Source(String assetId, String environmentId, SourceStatus status, Instant syncedAt) {}

    /* Writes the asset's fields in place, as @JsonUnwrapped does, but the environment of its identity: that one is
       unwrapped twice over, which a property's @JsonIgnoreProperties does not reach */
    static final class WithoutEnvironment extends ValueSerializer<Asset>
    {
        @Override
        public void serialize(Asset asset, JsonGenerator generator, SerializationContext provider)
        {
            ObjectNode node = provider.valueToTree(asset);
            node.remove("environmentId");
            for (Map.Entry<String, JsonNode> field : node.properties())
            {
                generator.writeName(field.getKey());
                generator.writeTree(field.getValue());
            }
        }

        /* The type id is an existing property, written with the others */
        @Override
        public void serializeWithType(Asset asset, JsonGenerator generator, SerializationContext provider, TypeSerializer typeSerializer)
        {
            this.serialize(asset, generator, provider);
        }

        @Override
        public boolean isUnwrappingSerializer()
        {
            return true;
        }

        @Override
        public ValueSerializer<Asset> unwrappingSerializer(NameTransformer unwrapper)
        {
            return this;
        }
    }
}
