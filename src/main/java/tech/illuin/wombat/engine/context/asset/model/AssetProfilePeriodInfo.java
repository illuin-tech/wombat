package tech.illuin.wombat.engine.context.asset.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;

import java.time.Instant;

/**
 * A period over which an asset had one profile, declared or inferred from the declared period {@code declaredId}.
 * {@code validTo} is {@code null} while the period is open.
 */
public record AssetProfilePeriodInfo(
    long id,
    String assetId,
    String assetType,
    ProfileKind kind,
    JsonNode profile,
    String profileClass,
    Long declaredId,
    Instant validFrom,
    Instant validTo
) {
    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    public static AssetProfilePeriodInfo from(AssetProfileHistory entity)
    {
        return new AssetProfilePeriodInfo(
            entity.id,
            entity.assetId,
            entity.assetType,
            entity.kind,
            profile(entity.profile),
            entity.profileClass,
            entity.declaredId,
            entity.validFrom,
            entity.validTo
        );
    }

    /* A profile that is not JSON is shown as written */
    private static JsonNode profile(String profile)
    {
        try {
            return MAPPER.readTree(profile);
        }
        catch (JsonProcessingException e) {
            return TextNode.valueOf(profile);
        }
    }
}
