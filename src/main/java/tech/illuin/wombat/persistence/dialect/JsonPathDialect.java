package tech.illuin.wombat.persistence.dialect;

/**
 * Renders a JSON text extraction over a TEXT payload column, per database backend.
 * <p>
 * The self-describing {@code data} columns (server_metrics, model_metrics) are stored as plain JSON
 * strings, and the native queries that filter or group on their keys are the only SQL in the app
 * that cannot be written once for every backend. SQLite (>= 3.38) and Postgres share the
 * {@code ->} and {@code ->>} operators, so the whole difference is the cast Postgres needs to reach
 * them. The terms' {@code metadata} is read the same way, a level deeper (a key's {@code type} and
 * {@code value}), its key bound as a parameter on the right of {@code ->}.
 * <p>
 * {@code assets.properties} holds JSON too, but is only ever read whole through the AssetConverter,
 * so no dialect-specific extraction is needed for it.
 */
public interface JsonPathDialect
{
    /** SQLite applies the operators straight to the TEXT column. */
    JsonPathDialect SQLITE = column -> column;

    /** Postgres only defines the operators on json/jsonb, so the TEXT payload is cast first. */
    JsonPathDialect POSTGRESQL = column -> column + "::jsonb";

    /**
     * @param column the TEXT column holding the JSON payload
     * @return an SQL expression reading that column as JSON, to apply {@code ->} and {@code ->>} to
     */
    String json(String column);

    /**
     * @param column the TEXT column holding the JSON payload
     * @param key    a top-level key of that payload, a compile-time constant: it is interpolated into the SQL as-is
     * @return an SQL expression yielding the value as text, NULL when absent
     */
    default String text(String column, String key)
    {
        return this.json(column) + " ->> '" + key + "'";
    }
}
