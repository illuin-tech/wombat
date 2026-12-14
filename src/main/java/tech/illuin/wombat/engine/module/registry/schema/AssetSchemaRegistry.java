package tech.illuin.wombat.engine.module.registry.schema;

import tech.illuin.wombat.core.asset.type.ModuleType;
import tools.jackson.databind.JsonNode;

import java.util.Optional;

public interface AssetSchemaRegistry
{
    Optional<JsonNode> getSchema(ModuleType type);
}
