-- An asset is stored in three parts: its base in assets.properties (its definition without the two others), its
-- profile in asset_profile_history and its configuration (the settings its resolvers read when resolving, e.g. the
-- namespaces of a cluster) in asset_configuration_history. Impacts and costs are evaluated, over each period, with the
-- profile and the configuration the asset had then. A period is open (valid_to NULL) while it holds the asset's current
-- part. Like assets, asset_id is not a foreign key: periods outlive the asset.
--   * Profile periods hold the profile of the asset's definition; one left to infer is inferred as the asset is now,
--     inferred profiles are not kept.
--   * Configuration periods hold the fields of the definition its configuration is derived from.
CREATE TABLE asset_profile_history (
    id             INTEGER PRIMARY KEY,
    asset_id       TEXT    NOT NULL,
    environment_id TEXT    NOT NULL,
    asset_type     TEXT    NOT NULL,
    profile        TEXT    NOT NULL,
    valid_from     INTEGER NOT NULL,
    valid_to       INTEGER
);

CREATE INDEX idx_asset_profile_history_asset ON asset_profile_history (asset_id, environment_id, valid_from);

CREATE TABLE asset_configuration_history (
    id             INTEGER PRIMARY KEY,
    asset_id       TEXT    NOT NULL,
    environment_id TEXT    NOT NULL,
    asset_type     TEXT    NOT NULL,
    configuration  TEXT    NOT NULL,
    valid_from     INTEGER NOT NULL,
    valid_to       INTEGER
);

CREATE INDEX idx_asset_configuration_history_asset ON asset_configuration_history (asset_id, environment_id, valid_from);

-- Backfilled from the snapshots of asset_config_history: a period starts with each change of profile (or of asset
-- type), and ends at the next one or at the asset's deletion. Changes keeping the profile start none. The past
-- configurations cannot be told apart without the modules: an asset's configuration history starts with its current one.
INSERT INTO asset_profile_history (asset_id, environment_id, asset_type, profile, valid_from, valid_to)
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
SELECT asset_id, environment_id, asset_type, profile, changed_at, ends_at
FROM periods
WHERE action <> 'DELETE' AND (ends_at IS NULL OR ends_at > changed_at);

-- Assets with no recorded change declare their current profile since their creation, until their deletion.
INSERT INTO asset_profile_history (asset_id, environment_id, asset_type, profile, valid_from, valid_to)
SELECT a.id, a.environment_id, a.type, json_extract(a.properties, '$.profile'), a.created_at, a.deleted_at
FROM assets a
WHERE json_extract(a.properties, '$.profile') IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM asset_profile_history h WHERE h.asset_id = a.id AND h.environment_id = a.environment_id
  );

-- The profile now lives in asset_profile_history only. The configuration fields need the modules to be told apart:
-- the app moves them at startup. The snapshots of every change are not kept.
UPDATE assets SET properties = json_remove(properties, '$.profile');

DROP TABLE asset_config_history;
