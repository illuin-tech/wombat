package tech.illuin.wombat.engine.context.asset.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;

import java.time.Instant;
import java.util.TreeSet;
import java.util.Set;
import java.util.List;
import java.util.ArrayList;

/**
 * @param changes the fields of the definition that differ from the previous change: none for the first one, and for a
 *                deletion
 */
public record AssetHistoryInfo(
    AssetConfigAction action,
    @JsonAlias("changed_at") Instant changedAt,
    JsonNode snapshot,
    List<Change> changes
) {
    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

    /**
     * @param newestFirst the changes of a page, newest first, followed by the change before them when there is one: the
     *                    last one shown is compared with it
     * @param limit       how many changes the page shows, all of them when null
     */
    public static List<AssetHistoryInfo> page(List<AssetConfigHistory> newestFirst, Integer limit)
    {
        List<AssetHistoryInfo> oldestFirst = new ArrayList<>();
        for (AssetConfigHistory change : newestFirst.reversed())
            oldestFirst.add(from(change, oldestFirst.isEmpty() ? null : oldestFirst.getLast()));
        List<AssetHistoryInfo> page = oldestFirst.reversed();
        return limit == null || page.size() <= limit ? page : page.subList(0, limit);
    }

    /**
     * @param previous the change before, null for the first one
     */
    public static AssetHistoryInfo from(AssetConfigHistory entity, AssetHistoryInfo previous)
    {
        try {
            JsonNode snapshot = MAPPER.readTree(entity.snapshot);
            List<Change> changes = previous != null && entity.action != AssetConfigAction.DELETE
                ? changes(previous.snapshot().path("data"), snapshot.path("data"))
                : List.of();
            return new AssetHistoryInfo(entity.action, entity.changedAt, snapshot, changes);
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to parse asset config snapshot for " + entity.assetId, e);
        }
    }

    /**
     * @return the fields of {@code after} that differ from {@code before}, objects compared field by field
     */
    static List<Change> changes(JsonNode before, JsonNode after)
    {
        List<Change> changes = new ArrayList<>();
        diff("", before, after, changes);
        return changes;
    }

    /* An object is compared field by field, anything else as a whole */
    private static void diff(String path, JsonNode before, JsonNode after, List<Change> changes)
    {
        if (before.isObject() && after.isObject())
        {
            Set<String> fields = new TreeSet<>(before.propertyNames());
            fields.addAll(after.propertyNames());
            for (String field : fields)
                diff(path.isEmpty() ? field : path + "." + field, before.path(field), after.path(field), changes);
        }
        else if (!before.equals(after))
            changes.add(new Change(path, before.isMissingNode() ? null : before, after.isMissingNode() ? null : after));
    }

    /**
     * A field of the asset the change set otherwise than the one before it.
     *
     * @param path   its path in the asset, e.g. {@code settings.namespaces}
     * @param before null for a field the asset did not have
     * @param after  null for a field the change removed
     */
    public record Change(String path, JsonNode before, JsonNode after) {}
}
