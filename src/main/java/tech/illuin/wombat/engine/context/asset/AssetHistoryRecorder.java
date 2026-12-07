package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;

import java.time.Instant;
import java.util.Optional;

/**
 * Records every change of an asset, those applied by the {@link tech.illuin.wombat.engine.context.EnvironmentReconciler}
 * and those made through the API: a snapshot of the asset in its {@link AssetConfigHistory}, and, when its declared
 * profile changes, a new period in its {@link AssetProfileHistory}. Its inferred profiles are recorded by
 * {@link InferredProfileRecorder}.
 */
@ApplicationScoped
public class AssetHistoryRecorder
{
    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

    private final AssetConfigHistoryRepository repository;
    private final AssetProfileHistoryRepository profiles;

    private static final Logger logger = LoggerFactory.getLogger(AssetHistoryRecorder.class);

    public AssetHistoryRecorder(AssetConfigHistoryRepository repository, AssetProfileHistoryRepository profiles)
    {
        this.repository = repository;
        this.profiles = profiles;
    }

    @Transactional
    public void record(AssetConfigAction action, AssetEntity entity)
    {
        Instant at = EnvironmentEntity.now();
        AssetConfigHistory change = AssetConfigHistory.of(action, entity, snapshot(entity));
        change.changedAt = at;
        this.repository.persist(change);
        this.recordProfile(action, entity, at);
    }

    /**
     * A deletion closes the asset's open periods. Another change opens a new declared one when it changes the asset's
     * profile or type, closing the inferred one, which was inferred from the former profile; it leaves the history as is
     * otherwise, or when the profile cannot be read from the asset.
     */
    private void recordProfile(AssetConfigAction action, AssetEntity entity, Instant at)
    {
        if (action == AssetConfigAction.DELETE)
        {
            this.profiles.closeOpen(entity.id, entity.environmentId, ProfileKind.DECLARED, at);
            this.profiles.closeOpen(entity.id, entity.environmentId, ProfileKind.INFERRED, at);
            return;
        }

        Optional<JsonNode> profile = profile(entity.properties);
        if (profile.isEmpty())
        {
            logger.debug("The profile of asset {} cannot be read from its definition, its profile history is left as is", entity.id);
            return;
        }
        Optional<AssetProfileHistory> open = this.profiles.findOpen(entity.id, entity.environmentId, ProfileKind.DECLARED);
        if (open.isPresent() && open.get().assetType.equals(entity.type) && read(open.get().profile).equals(profile))
            return;

        this.profiles.open(AssetProfileHistory.declared(entity, profile.get().toString(), at));
        this.profiles.closeOpen(entity.id, entity.environmentId, ProfileKind.INFERRED, at);
    }

    /**
     * Taken from the asset's definition rather than serialized on its own, which would leave out the type information
     * the profile is read back with. Read from its text, as recorded profiles are, so that equal profiles compare equal.
     *
     * @return the profile of {@code asset} as written in its definition
     */
    private static Optional<JsonNode> profile(Asset asset)
    {
        Optional<JsonNode> definition = asset instanceof UnrecognizedAsset unrecognized
            ? Optional.ofNullable(unrecognized.rawJson()).flatMap(AssetHistoryRecorder::read)
            : write(asset).flatMap(AssetHistoryRecorder::read);
        return definition
            .map(node -> node.get("profile"))
            .filter(node -> !node.isNull());
    }

    private static Optional<String> write(Asset asset)
    {
        try {
            return asset == null ? Optional.empty() : Optional.of(MAPPER.writeValueAsString(asset));
        }
        catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    private static Optional<JsonNode> read(String json)
    {
        try {
            return Optional.of(MAPPER.readTree(json));
        }
        catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    private static String snapshot(AssetEntity entity)
    {
        try {
            return MAPPER.writeValueAsString(new AssetSnapshot(entity.id, entity.name, entity.type, entity.disabledAt != null, entity.properties));
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize asset config snapshot for " + entity.id, e);
        }
    }

    private record AssetSnapshot(
        String id,
        String name,
        String type,
        boolean disabled,
        Asset data
    ) {}
}
