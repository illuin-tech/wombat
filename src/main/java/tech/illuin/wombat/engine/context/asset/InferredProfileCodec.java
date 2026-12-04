package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.fasterxml.jackson.databind.type.TypeFactory;
import jakarta.enterprise.context.ApplicationScoped;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.InferredProfile;
import tech.illuin.wombat.core.asset.profile.ProfileOrigin;
import tech.illuin.wombat.core.module.WombatModule;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Writes inferred profiles to text and reads them back. Unlike declared ones, they are no part of an asset's definition:
 * each is written with its class, and so is its {@link ProfileOrigin}, an interface the modules implement with enums.
 * <p>
 * Only classes implementing both {@link AssetProfile} and {@link InferredProfile} are read back, and only origins
 * implementing {@link ProfileOrigin}, loaded by the modules' class loaders: those of extension modules see the shipped
 * ones' too.
 */
@ApplicationScoped
public class InferredProfileCodec
{
    private final List<JsonMapper> mappers;

    private static final Logger logger = LoggerFactory.getLogger(InferredProfileCodec.class);

    public InferredProfileCodec(List<WombatModule> modules)
    {
        Set<ClassLoader> loaders = new LinkedHashSet<>();
        for (WombatModule module : modules)
            loaders.add(module.getClass().getClassLoader());
        loaders.add(InferredProfileCodec.class.getClassLoader());

        List<JsonMapper> mappers = new ArrayList<>();
        for (ClassLoader loader : loaders)
            mappers.add(mapper(loader));
        this.mappers = List.copyOf(mappers);
    }

    /**
     * @return {@code profile} written to text with its class; empty when it is not an inferred profile, or cannot be written
     */
    public Optional<Encoded> encode(AssetProfile profile)
    {
        try {
            if (!(profile instanceof InferredProfile))
                return Optional.empty();
            return Optional.of(new Encoded(profile.getClass().getName(), this.mappers.getFirst().writeValueAsString(profile)));
        }
        catch (JsonProcessingException e) {
            logger.warn("Cannot write inferred profile {}: {}", profile.getClass().getName(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * @return the profile {@link #encode(AssetProfile)} wrote, empty when its class is no inferred profile any module
     *         knows, or it cannot be read back as one
     */
    public Optional<AssetProfile> decode(String profileClass, String profile)
    {
        for (JsonMapper mapper : this.mappers)
        {
            Optional<AssetProfile> decoded = this.decode(mapper, profileClass, profile);
            if (decoded.isPresent())
                return decoded;
        }
        return Optional.empty();
    }

    /**
     * @return whether two profiles {@link #encode(AssetProfile)} wrote are the same profile
     */
    public boolean same(Encoded first, Encoded second)
    {
        return first.profileClass().equals(second.profileClass())
            && this.tree(first.profile()).flatMap(tree -> this.tree(second.profile()).map(tree::equals)).orElse(false);
    }

    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<AssetProfile> decode(JsonMapper mapper, String profileClass, String profile)
    {
        try {
            Class<?> type = Class.forName(profileClass, false, mapper.getTypeFactory().getClassLoader());
            if (!AssetProfile.class.isAssignableFrom(type) || !InferredProfile.class.isAssignableFrom(type))
                return Optional.empty();
            return Optional.ofNullable((AssetProfile) mapper.readValue(profile, type));
        }
        catch (ClassNotFoundException | LinkageError e) {
            return Optional.empty();
        }
        catch (Exception e) {
            logger.debug("Cannot read back inferred profile {}: {}", profileClass, e.getMessage());
            return Optional.empty();
        }
    }

    private Optional<JsonNode> tree(String profile)
    {
        try {
            return Optional.of(this.mappers.getFirst().readTree(profile));
        }
        catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    private static JsonMapper mapper(ClassLoader loader)
    {
        SimpleModule origins = new SimpleModule("inferred-profile-origins");
        origins.addSerializer(ProfileOrigin.class, new OriginSerializer());
        origins.addDeserializer(ProfileOrigin.class, new OriginDeserializer(loader));
        return JsonMapper.builder()
            .findAndAddModules()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .addModule(origins)
            .typeFactory(TypeFactory.defaultInstance().withClassLoader(loader))
            .build();
    }

    /**
     * @param profileClass the class {@code profile} is read back as
     */
    public record Encoded(String profileClass, String profile) {}

    /** An origin is a constant of an enum implementing {@link ProfileOrigin}: written as its class and name. */
    private static final class OriginSerializer extends StdSerializer<ProfileOrigin>
    {
        private OriginSerializer()
        {
            super(ProfileOrigin.class);
        }

        @Override
        public void serialize(ProfileOrigin origin, JsonGenerator generator, SerializerProvider provider) throws IOException
        {
            if (!(origin instanceof Enum<?> constant))
                throw new JsonMappingException(generator, "Origin " + origin.getClass().getName() + " is no enum constant");
            generator.writeStartObject();
            generator.writeStringField("class", constant.getDeclaringClass().getName());
            generator.writeStringField("name", constant.name());
            generator.writeEndObject();
        }
    }

    private static final class OriginDeserializer extends StdDeserializer<ProfileOrigin>
    {
        private final ClassLoader loader;

        private OriginDeserializer(ClassLoader loader)
        {
            super(ProfileOrigin.class);
            this.loader = loader;
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public ProfileOrigin deserialize(JsonParser parser, DeserializationContext context) throws IOException
        {
            JsonNode node = parser.readValueAsTree();
            String className = node.path("class").asText();
            try {
                Class<?> type = Class.forName(className, false, this.loader);
                if (!type.isEnum() || !ProfileOrigin.class.isAssignableFrom(type))
                    throw new JsonMappingException(parser, "Class " + className + " is no enum of profile origins");
                return (ProfileOrigin) Enum.valueOf((Class) type, node.path("name").asText());
            }
            catch (ClassNotFoundException | IllegalArgumentException e) {
                throw new JsonMappingException(parser, "Unknown profile origin " + className + "." + node.path("name").asText(), e);
            }
        }
    }
}
