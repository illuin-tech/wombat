-- The profiles each asset had over time: impacts and costs are evaluated, over each period, with the profile it had
-- then. A period is open (valid_to NULL) while its profile is the asset's current one. Like asset_config_history,
-- asset_id is not a foreign key: periods outlive the asset.
--   * DECLARED periods hold the profile of the asset's definition.
--   * INFERRED periods hold a profile inferred from a declared one (e.g. from a cluster's nodes), which declared_id
--     points to, and profile_class tells the class it is read back as.
CREATE TABLE asset_profile_history (
    id             INTEGER PRIMARY KEY,
    asset_id       TEXT    NOT NULL,
    environment_id TEXT    NOT NULL,
    asset_type     TEXT    NOT NULL,
    kind           TEXT    NOT NULL,
    profile        TEXT    NOT NULL,
    profile_class  TEXT,
    declared_id    INTEGER,
    valid_from     INTEGER NOT NULL,
    valid_to       INTEGER
);

CREATE INDEX idx_asset_profile_history_asset ON asset_profile_history (asset_id, environment_id, kind, valid_from);
CREATE INDEX idx_asset_profile_history_declared ON asset_profile_history (declared_id);

-- Backfilled from the snapshots of asset_config_history: a period starts with each change of profile (or of asset
-- type), and ends at the next one or at the asset's deletion. Changes keeping the profile start none.
INSERT INTO asset_profile_history (asset_id, environment_id, asset_type, kind, profile, valid_from, valid_to)
WITH changes AS (
    SELECT
        id,
        asset_id,
        environment_id,
        action,
        changed_at,
        json_extract(snapshot, '$.type') AS asset_type,
        json_extract(snapshot, '$.data.profile') AS profile
    FROM asset_config_history
),
ordered AS (
    SELECT
        *,
        LAG(action) OVER (PARTITION BY asset_id, environment_id ORDER BY changed_at, id) AS previous_action,
        LAG(asset_type) OVER (PARTITION BY asset_id, environment_id ORDER BY changed_at, id) AS previous_type,
        LAG(profile) OVER (PARTITION BY asset_id, environment_id ORDER BY changed_at, id) AS previous_profile
    FROM changes
),
boundaries AS (
    SELECT *
    FROM ordered
    WHERE (
        action <> 'DELETE' AND asset_type IS NOT NULL AND profile IS NOT NULL AND (
            previous_action IS NULL OR previous_action = 'DELETE'
            OR previous_type IS NOT asset_type OR previous_profile IS NOT profile
        )
    ) OR (action = 'DELETE' AND previous_action IS NOT NULL AND previous_action <> 'DELETE')
),
periods AS (
    SELECT
        *,
        LEAD(changed_at) OVER (PARTITION BY asset_id, environment_id ORDER BY changed_at, id) AS ends_at
    FROM boundaries
)
SELECT asset_id, environment_id, asset_type, 'DECLARED', profile, changed_at, ends_at
FROM periods
WHERE action <> 'DELETE' AND (ends_at IS NULL OR ends_at > changed_at);

-- Assets with no recorded change declare their current profile since their creation.
INSERT INTO asset_profile_history (asset_id, environment_id, asset_type, kind, profile, valid_from, valid_to)
SELECT a.id, a.environment_id, a.type, 'DECLARED', json_extract(a.properties, '$.profile'), a.created_at, NULL
FROM assets a
WHERE a.deleted_at IS NULL
  AND json_extract(a.properties, '$.profile') IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM asset_profile_history h WHERE h.asset_id = a.id AND h.environment_id = a.environment_id
  );
