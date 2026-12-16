package tech.illuin.wombat.engine.context.asset.model;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.StringNode;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;

import java.time.Instant;
import java.util.List;

/**
 * The history of an asset: the profiles it declared and its configurations, each over a period, oldest first; a
 * period's {@code validTo} is {@code null} while it is open.
 */
public record AssetHistoryInfo(
    List<Profile> profiles,
    List<Configuration> configurations
) {
    public static AssetHistoryInfo from(List<AssetProfileHistory> profiles, List<AssetConfigurationHistory> configurations, JsonMapper mapper)
    {
        return new AssetHistoryInfo(
            profiles.stream()
                .map(period -> new Profile(period.id, period.assetType, json(period.profile, mapper), period.validFrom, period.validTo))
                .toList(),
            configurations.stream()
                .map(period -> new Configuration(period.id, period.assetType, json(period.configuration, mapper), period.validFrom, period.validTo))
                .toList()
        );
    }

    /* A value that is not JSON is shown as written */
    private static JsonNode json(String value, JsonMapper mapper)
    {
        try {
            return mapper.readTree(value);
        }
        catch (JacksonException e) {
            return StringNode.valueOf(value);
        }
    }

    public record Profile(long id, String assetType, JsonNode profile, Instant validFrom, Instant validTo) {}

    /**
     * @param configuration the fields of the asset's definition its configuration is derived from
     */
    public record Configuration(long id, String assetType, JsonNode configuration, Instant validFrom, Instant validTo) {}
}
