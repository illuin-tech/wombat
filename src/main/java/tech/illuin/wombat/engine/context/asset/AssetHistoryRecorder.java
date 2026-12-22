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
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;

/**
 * Records every change of an asset, those applied by the {@link tech.illuin.wombat.engine.context.EnvironmentReconciler}
 * and those made through the API: a snapshot appended to its {@link AssetConfigHistory}, the audit, and a row of the
 * history of its declared profile when it changed, which its evaluation reads.
 */
@ApplicationScoped
public class AssetHistoryRecorder
{
    private final AssetConfigHistoryRepository audit;
    private final AssetProfileHistoryRepository profiles;
    private final AssetInferredProfileHistoryRepository inferred;
    private final JsonMapper mapper;

    public AssetHistoryRecorder(
        AssetConfigHistoryRepository audit,
        AssetProfileHistoryRepository profiles,
        AssetInferredProfileHistoryRepository inferred,
        JsonMapper mapper
    ) {
        this.audit = audit;
        this.profiles = profiles;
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
     * Appends a row when the profile {@code asset} declares differs from its last row, from {@code at}. What was resolved
     * from the former one no longer holds: a gap follows in the profiles resolved, which the next one resolved fills from
     * its start, so that it never covers what was declared before. A change of settings is not recorded: the next
     * profile resolved from the new ones replaces the last from when it is resolved.
     */
    void recordDeclared(Asset asset, Instant at)
    {
        if (UnrecognizedAsset.is(asset))
            return;
        JsonNode definition = this.mapper.valueToTree(asset);
        String assetId = asset.identity().id();
        String environmentId = asset.identity().environmentId();

        String profile = definition.get("profile").toString();
        if (this.profiles.findLatest(assetId, environmentId).map(AssetHistoryRow::value).equals(Optional.of(profile)))
            return;
        this.profiles.append(AssetProfileHistory.of(assetId, environmentId, asset.identity().assetType(), at, profile));
        if (this.inferred.findLatest(assetId, environmentId).isPresent())
            this.inferred.append(AssetInferredProfileHistory.gap(assetId, environmentId, at));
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
