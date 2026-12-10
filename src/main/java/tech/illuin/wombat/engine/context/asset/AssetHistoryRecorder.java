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
import tech.illuin.wombat.engine.context.asset.AssetDefinitions.Parts;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Stores every change of an asset, those applied by the {@link tech.illuin.wombat.engine.context.EnvironmentReconciler}
 * and those made through the API, in the parts an asset is stored as ({@link AssetDefinitions}): its base on the
 * entity, and, when they change, a new period of its profile in {@link AssetProfileHistory} and of its configuration in
 * {@link AssetConfigurationHistory}, closing the profile inferred from the former ones. Inferred profiles are recorded by
 * {@link InferredProfileRecorder}.
 */
@ApplicationScoped
public class AssetHistoryRecorder
{
    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

    private final AssetProfileHistoryRepository profiles;
    private final AssetConfigurationHistoryRepository configurations;
    private final AssetDefinitions definitions;

    private static final Logger logger = LoggerFactory.getLogger(AssetHistoryRecorder.class);

    public AssetHistoryRecorder(AssetProfileHistoryRepository profiles, AssetConfigurationHistoryRepository configurations, AssetDefinitions definitions)
    {
        this.profiles = profiles;
        this.configurations = configurations;
        this.definitions = definitions;
    }

    /**
     * A deletion closes the asset's open periods. Another change stores the asset's base, and opens a new period of its
     * profile or of its configuration when it changed (or its type did), closing the inferred profile. A change of either
     * is a change of the asset, though its row may be left as is: it is then marked updated.
     *
     * @throws IllegalStateException when the asset cannot be stored in parts, a module error
     */
    @Transactional
    public void record(AssetConfigAction action, AssetEntity entity)
    {
        Instant at = EnvironmentEntity.now();
        if (action == AssetConfigAction.DELETE)
        {
            this.profiles.closeOpen(entity.id, entity.environmentId, ProfileKind.DECLARED, at);
            this.profiles.closeOpen(entity.id, entity.environmentId, ProfileKind.INFERRED, at);
            this.configurations.closeOpen(entity.id, entity.environmentId, at);
            return;
        }

        Parts parts = this.definitions.split(entity.properties);
        entity.base = parts.base();
        boolean profileChanged = this.recordProfile(entity, parts, at);
        boolean configurationChanged = this.recordConfiguration(entity, parts, at);
        if (profileChanged || configurationChanged)
        {
            /* What was inferred was inferred from the former profile and configuration, e.g. other namespaces */
            this.profiles.closeOpen(entity.id, entity.environmentId, ProfileKind.INFERRED, at);
            entity.updatedAt = at;
        }
    }

    /**
     * Opens a new period when the profile changed; none when it cannot be read from the asset.
     *
     * @return whether a period was opened
     */
    private boolean recordProfile(AssetEntity entity, Parts parts, Instant at)
    {
        if (parts.profile() == null)
        {
            logger.debug("The profile of asset {} cannot be read from its definition, its profile history is left as is", entity.id);
            return false;
        }
        Optional<AssetProfileHistory> open = this.profiles.findOpen(entity.id, entity.environmentId, ProfileKind.DECLARED);
        if (open.isPresent() && open.get().assetType.equals(entity.type) && this.sameProfile(entity.properties, parts, open.get().profile))
            return false;

        this.profiles.open(AssetProfileHistory.of(entity, parts.profile(), at));
        return true;
    }

    /**
     * Opens a new period when the configuration changed, closes the open one when the asset no longer has any. An asset
     * whose module is missing tells no configuration: only a change of its profile or type is seen.
     *
     * @return whether a period was opened or closed
     */
    private boolean recordConfiguration(AssetEntity entity, Parts parts, Instant at)
    {
        if (entity.properties instanceof UnrecognizedAsset)
            return false;
        Optional<AssetConfigurationHistory> open = this.configurations.findOpen(entity.id, entity.environmentId);
        if (parts.configuration() == null)
        {
            if (open.isEmpty())
                return false;
            this.configurations.closeOpen(entity.id, entity.environmentId, at);
            return true;
        }
        if (open.isPresent() && open.get().assetType.equals(entity.type) && this.sameConfiguration(entity.properties, parts, open.get().configuration))
            return false;

        this.configurations.open(AssetConfigurationHistory.of(entity, parts.configuration(), at));
        return true;
    }

    /* Compared as read back rather than as written: equal values may be written apart, e.g. numbers or sets */
    private boolean sameProfile(Asset asset, Parts parts, String recorded)
    {
        if (asset instanceof UnrecognizedAsset)
            return read(recorded).equals(read(parts.profile()));
        return this.readBack(parts.base(), recorded, parts.configuration())
            .map(other -> Objects.equals(other.profile(), asset.profile()))
            .orElse(false);
    }

    private boolean sameConfiguration(Asset asset, Parts parts, String recorded)
    {
        return this.readBack(parts.base(), parts.profile(), recorded)
            .map(other -> Objects.equals(other.configuration(), asset.configuration()))
            .orElse(false);
    }

    /* A recorded part that cannot be read back with the asset's base is a change */
    private Optional<Asset> readBack(String base, String profile, String configuration)
    {
        try {
            return Optional.of(this.definitions.assemble(base, profile, configuration));
        }
        catch (IllegalStateException e) {
            return Optional.empty();
        }
    }

    private static Optional<JsonNode> read(String json)
    {
        try {
            return json == null ? Optional.empty() : Optional.of(MAPPER.readTree(json));
        }
        catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }
}
