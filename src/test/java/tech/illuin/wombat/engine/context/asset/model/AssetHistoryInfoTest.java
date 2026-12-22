package tech.illuin.wombat.engine.context.asset.model;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigHistory;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AssetHistoryInfoTest
{

    @Test
    void mapsActionAndTimestampAndParsesTheSnapshotIntoJson()
    {
        AssetConfigHistory entity = new AssetConfigHistory();
        entity.assetId = "a1";
        entity.environmentId = "e1";
        entity.action = AssetConfigAction.CREATE;
        entity.changedAt = Instant.ofEpochMilli(5);
        entity.snapshot = "{\"id\":\"a1\",\"name\":\"Asset 1\",\"type\":\"LLM_STATIC\"}";

        AssetHistoryInfo info = AssetHistoryInfo.from(entity, null);

        assertEquals(AssetConfigAction.CREATE, info.action());
        assertEquals(Instant.ofEpochMilli(5), info.changedAt());
        assertEquals("a1", info.snapshot().get("id").asText());
        assertEquals("Asset 1", info.snapshot().get("name").asText());
    }

    @Test
    void tellsTheFieldsSetOtherwiseThanTheChangeBefore_anObjectFieldByField_anythingElseAsAWhole()
    {
        AssetHistoryInfo created = AssetHistoryInfo.from(change(AssetConfigAction.CREATE, """
            {"id":"a1","data":{"profile":{"location":"FRA","lifespan":"5y"},"settings":{"namespaces":["a"]}}}"""), null);

        AssetHistoryInfo updated = AssetHistoryInfo.from(change(AssetConfigAction.UPDATE, """
            {"id":"a1","data":{"profile":{"location":"USA"},"settings":{"namespaces":["a","b"],"period":"5s"}}}"""), created);

        assertEquals(List.of(), created.changes());
        assertEquals(
            List.of("profile.lifespan: \"5y\" -> null", "profile.location: \"FRA\" -> \"USA\"", "settings.namespaces: [\"a\"] -> [\"a\",\"b\"]", "settings.period: null -> \"5s\""),
            updated.changes().stream().map(change -> change.path() + ": " + change.before() + " -> " + change.after()).toList()
        );
    }

    @Test
    void failsFastWhenTheStoredSnapshotIsNotValidJson()
    {
        AssetConfigHistory entity = new AssetConfigHistory();
        entity.assetId = "a1";
        entity.action = AssetConfigAction.UPDATE;
        entity.changedAt = Instant.ofEpochMilli(5);
        entity.snapshot = "not-json";

        assertThrows(IllegalStateException.class, () -> AssetHistoryInfo.from(entity, null));
    }

    private static AssetConfigHistory change(AssetConfigAction action, String snapshot)
    {
        AssetConfigHistory entity = new AssetConfigHistory();
        entity.assetId = "a1";
        entity.action = action;
        entity.changedAt = Instant.ofEpochMilli(5);
        entity.snapshot = snapshot;
        return entity;
    }
}
