package tech.illuin.wombat.engine.context.asset;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetHistoryRow;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetSettingsHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetSettingsHistoryRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;

/**
 * Records every change of an asset, those applied by the {@link tech.illuin.wombat.engine.context.EnvironmentReconciler}
 * and those made through the API: a snapshot appended to its {@link AssetConfigHistory}, the audit, and a row of the
 * history of each part of what it declares that changed, its profile and its settings, which its evaluation reads.
 */
@ApplicationScoped
public class AssetHistoryRecorder
{
    private final AssetConfigHistoryRepository audit;
    private final AssetProfileHistoryRepository profiles;
    private final AssetSettingsHistoryRepository settings;
    private final AssetInferredProfileHistoryRepository inferred;
    private final JsonMapper mapper;

    public AssetHistoryRecorder(
        AssetConfigHistoryRepository audit,
        AssetProfileHistoryRepository profiles,
        AssetSettingsHistoryRepository settings,
        AssetInferredProfileHistoryRepository inferred,
        JsonMapper mapper
    ) {
        this.audit = audit;
        this.profiles = profiles;
        this.settings = settings;
        this.inferred = inferred;
        this.mapper = mapper;
    }

    public void record(AssetConfigAction action, AssetEntity entity)
    {
        this.audit.persist(AssetConfigHistory.of(action, entity, this.snapshot(entity)));
        if (action != AssetConfigAction.DELETE)
            this.recordDeclared(entity.properties, EnvironmentEntity.now());
    }

    /**
     * Appends a row for each part of what {@code asset} declares that differs from its last row, from {@code at}. The
     * profile inferred from the former ones no longer holds when either changed: an empty row follows the last one
     * inferred.
     */
    void recordDeclared(Asset asset, Instant at)
    {
        if (UnrecognizedAsset.is(asset))
            return;
        JsonNode definition = this.mapper.valueToTree(asset);
        String assetId = asset.identity().id();
        String environmentId = asset.identity().environmentId();
        String type = asset.identity().assetType();

        String profile = definition.get("profile").toString();
        boolean changed = false;
        if (!latest(this.profiles.findLatest(assetId, environmentId)).equals(Optional.of(profile)))
        {
            this.profiles.append(AssetProfileHistory.of(assetId, environmentId, type, at, profile));
            changed = true;
        }
        if (definition.get("settings") != null)
        {
            String settings = definition.get("settings").toString();
            if (!latest(this.settings.findLatest(assetId, environmentId)).equals(Optional.of(settings)))
            {
                this.settings.append(AssetSettingsHistory.of(assetId, environmentId, type, at, settings));
                changed = true;
            }
        }
        if (changed && latest(this.inferred.findLatest(assetId, environmentId)).isPresent())
            this.inferred.append(AssetInferredProfileHistory.of(assetId, environmentId, at, null));
    }

    private static Optional<String> latest(Optional<? extends AssetHistoryRow> row)
    {
        return row.map(AssetHistoryRow::value);
    }

    private String snapshot(AssetEntity entity)
    {
        try {
            return this.mapper.writeValueAsString(new AssetSnapshot(entity.id, entity.name, entity.type, entity.properties));
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to serialize asset config snapshot for " + entity.id, e);
        }
    }

    private record AssetSnapshot(
        String id,
        String name,
        String type,
        Asset data
    ) {}
}
