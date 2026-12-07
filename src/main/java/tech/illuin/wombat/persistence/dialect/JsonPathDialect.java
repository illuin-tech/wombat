package tech.illuin.wombat.persistence.dialect;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Renders a JSON text extraction over a TEXT payload column, per database backend.
 * <p>
 * The self-describing {@code data} columns (server_metrics, model_metrics) are stored as plain JSON
 * strings, and the native queries that filter or group on their keys are the only SQL in the app
 * that cannot be written once for every backend. SQLite (>= 3.38) and Postgres share the
 * {@code ->>} operator, so the whole difference is the cast Postgres needs to reach it. The terms'
 * {@code metadata} is read the same way, a level deeper (a key's {@code type} and {@code value}).
 * <p>
 * {@code assets.properties} holds JSON too, but is only ever read whole through the AssetConverter,
 * so no dialect-specific extraction is needed for it.
 * <p>
 * Keys are expected to be compile-time constants, or checked as kebab-case — they are interpolated
 * into the SQL as-is.
 */
public interface JsonPathDialect
{
    /** SQLite applies {@code ->>} straight to the TEXT column, a bare key meaning {@code $."key"}. */
    JsonPathDialect SQLITE = (column, path) -> path.length == 1
        ? column + " ->> '" + path[0] + "'"
        : column + " ->> '$" + Arrays.stream(path).map(key -> ".\"" + key + "\"").collect(Collectors.joining()) + "'";

    /** Postgres only defines {@code ->>} on json/jsonb, so the TEXT payload is cast first. */
    JsonPathDialect POSTGRESQL = (column, path) -> path.length == 1
        ? column + "::jsonb ->> '" + path[0] + "'"
        : column + "::jsonb #>> '{" + String.join(",", path) + "}'";

    /**
     * @param column the TEXT column holding the JSON payload
     * @param path   a top-level key of that payload, then the keys within it, if any
     * @return an SQL expression yielding the value as text, NULL when absent
     */
    String text(String column, String... path);
}
