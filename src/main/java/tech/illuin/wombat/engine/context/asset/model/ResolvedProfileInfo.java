package tech.illuin.wombat.engine.context.asset.model;

import tech.illuin.wombat.engine.context.asset.model.AssetHistoryInfo.Change;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A profile resolved for an asset from what it declared, as recorded, like the snapshots of its history: its module's own
 * JSON, where it comes from and what it had to assume. A gap follows an edit of the declared profile, until a profile
 * is resolved from it.
 *
 * @param validFrom from when it holds, until the one after it
 * @param profile   null for a gap
 * @param origin    {@code {name, label, description}}, null for a gap
 * @param changes   what differs from the profile resolved before it, its origin and warnings included: null when there is
 *                  none to compare with, it being the first one resolved since the declared profile was set, or a gap
 */
public record ResolvedProfileInfo(
    Instant validFrom,
    JsonNode profile,
    JsonNode origin,
    List<String> warnings,
    List<Change> changes
) {
    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

    /**
     * @param newestFirst the rows of a page, newest first, followed by the row before them when there is one: the last one
     *                    shown is compared with it
     * @param limit       how many rows the page shows, all of them when null
     */
    public static List<ResolvedProfileInfo> page(List<AssetInferredProfileHistory> newestFirst, Integer limit)
    {
        List<ResolvedProfileInfo> page = new ArrayList<>();
        for (int i = 0 ; i < newestFirst.size() && (limit == null || i < limit) ; i++)
            page.add(from(newestFirst.get(i), i + 1 < newestFirst.size() ? newestFirst.get(i + 1) : null));
        return page;
    }

    private static ResolvedProfileInfo from(AssetInferredProfileHistory row, AssetInferredProfileHistory previous)
    {
        boolean comparable = row.profile != null && previous != null && previous.profile != null;
        return new ResolvedProfileInfo(
            row.validFrom,
            read(row.profile),
            read(row.origin),
            row.warnings == null ? List.of() : List.of(MAPPER.readValue(row.warnings, String[].class)),
            comparable ? AssetHistoryInfo.changes(parts(previous), parts(row)) : null
        );
    }

    /* What a change is told on: the profile, its origin and its warnings */
    private static ObjectNode parts(AssetInferredProfileHistory row)
    {
        ObjectNode parts = MAPPER.createObjectNode();
        parts.set("profile", read(row.profile));
        parts.set("origin", read(row.origin));
        parts.set("warnings", read(row.warnings));
        return parts;
    }

    private static JsonNode read(String json)
    {
        if (json == null)
            return null;
        try {
            return MAPPER.readTree(json);
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to parse a resolved profile: " + e.getOriginalMessage(), e);
        }
    }
}
