-- Token counts by kind, each null when the row's source does not measure that kind. data holds the same counts under
-- tokens, keyed by kind. SQLite cannot drop a NOT NULL constraint, so the table is rebuilt.
CREATE TABLE model_metrics_new (
    id                  INTEGER PRIMARY KEY,
    instant_ms          INTEGER NOT NULL,
    asset_id            TEXT    NOT NULL,
    environment_id      TEXT    NOT NULL,
    asset_type          TEXT    NOT NULL,
    data                TEXT    NOT NULL,
    output_tokens       INTEGER,
    input_tokens        INTEGER,
    cached_input_tokens INTEGER,
    request_count       INTEGER NOT NULL DEFAULT 0,
    compacted           INTEGER NOT NULL DEFAULT 0
);

INSERT INTO model_metrics_new (id, instant_ms, asset_id, environment_id, asset_type, data, output_tokens, request_count, compacted)
    SELECT id, instant_ms, asset_id, environment_id, asset_type,
           CASE
               WHEN data ->> 'outputTokens' IS NULL THEN data
               ELSE json_set(json_remove(data, '$.outputTokens'), '$.tokens', json_object('OUTPUT', data ->> 'outputTokens'))
           END,
           output_tokens, request_count, compacted
    FROM model_metrics;

DROP TABLE model_metrics;

ALTER TABLE model_metrics_new RENAME TO model_metrics;

CREATE INDEX idx_model_metrics_asset_instant ON model_metrics (asset_id, instant_ms);
