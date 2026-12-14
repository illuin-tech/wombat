package tech.illuin.wombat.engine.context.asset.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;

import java.time.Instant;

public record AssetHistoryInfo(
    AssetConfigAction action,
    @JsonAlias("changed_at") Instant changedAt,
    JsonNode snapshot
) {
    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

    public static AssetHistoryInfo from(AssetConfigHistory entity)
    {
        try {
            return new AssetHistoryInfo(entity.action, entity.changedAt, MAPPER.readTree(entity.snapshot));
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to parse asset config snapshot for " + entity.assetId, e);
        }
    }
}
