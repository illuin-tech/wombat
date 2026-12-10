package tech.illuin.wombat.engine.context.asset.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The history of an asset: the profiles it declared, each with the profiles inferred from it, and its configurations,
 * each over a period, oldest first; a period's {@code validTo} is {@code null} while it is open.
 */
public record AssetHistoryInfo(
    List<Profile> profiles,
    List<Configuration> configurations
) {
    /**
     * @param profiles every period of the asset's profile history, declared and inferred
     */
    public static AssetHistoryInfo from(List<AssetProfileHistory> profiles, List<AssetConfigurationHistory> configurations, JsonMapper mapper)
    {
        Map<Long, List<InferredProfile>> inferred = profiles.stream()
            .filter(period -> period.kind == ProfileKind.INFERRED && period.declaredId != null)
            .collect(Collectors.groupingBy(
                period -> period.declaredId,
                Collectors.mapping(period -> new InferredProfile(period.id, period.format, json(period.profile, mapper), period.validFrom, period.validTo), Collectors.toList())
            ));
        return new AssetHistoryInfo(
            profiles.stream()
                .filter(period -> period.kind == ProfileKind.DECLARED)
                .map(period -> new Profile(period.id, period.assetType, json(period.profile, mapper), period.validFrom, period.validTo, inferred.getOrDefault(period.id, List.of())))
                .toList(),
            configurations.stream()
                .map(period -> new Configuration(period.id, period.assetType, json(period.configuration, mapper), period.validFrom, period.validTo))
                .toList()
        );
    }

    /* A value that is not JSON (e.g. a profile a module records in a format of its own) is shown as written */
    private static JsonNode json(String value, JsonMapper mapper)
    {
        try {
            return mapper.readTree(value);
        }
        catch (JsonProcessingException e) {
            return TextNode.valueOf(value);
        }
    }

    /**
     * @param inferred the profiles inferred from it, oldest first
     */
    public record Profile(long id, String assetType, JsonNode profile, Instant validFrom, Instant validTo, List<InferredProfile> inferred) {}

    /**
     * @param format  the format its module recorded it in, e.g. {@code wombat.server.v1}
     * @param profile the profile as recorded
     */
    public record InferredProfile(long id, String format, JsonNode profile, Instant validFrom, Instant validTo) {}

    /**
     * @param configuration the fields of the asset's definition its configuration is derived from
     */
    public record Configuration(long id, String assetType, JsonNode configuration, Instant validFrom, Instant validTo) {}
}
