-- What an asset declared over time: a row is written when its profile changes, and holds it from valid_from until the
-- next row of the asset. asset_id is intentionally NOT a foreign key: the history outlives
-- the asset, as the audit does.
CREATE TABLE asset_profile_history (
    id             INTEGER PRIMARY KEY,
    asset_id       TEXT    NOT NULL,
    environment_id TEXT    NOT NULL,
    asset_type     TEXT    NOT NULL,
    valid_from     INTEGER NOT NULL,
    profile        TEXT    NOT NULL
);

CREATE INDEX idx_asset_profile_history_asset ON asset_profile_history (asset_id, valid_from);

-- Every asset starts with the profile it declares, held since it was created: what is resolved from it is only recorded
-- for an asset with a row, and the first edit must leave the time before it as is.
INSERT INTO asset_profile_history (asset_id, environment_id, asset_type, valid_from, profile)
SELECT id, environment_id, type, created_at, json_extract(properties, '$.profile')
  FROM assets
 WHERE json_type(properties, '$.profile') = 'object';

-- The profiles resolved from what an asset declared, e.g. its cluster's nodes: the profile, one of its module's own as
-- JSON, its origin and its warnings. A NULL profile follows an edit of the declared profile: nothing was resolved from
-- it yet.
CREATE TABLE asset_inferred_profile_history (
    id             INTEGER PRIMARY KEY,
    asset_id       TEXT    NOT NULL,
    environment_id TEXT    NOT NULL,
    valid_from     INTEGER NOT NULL,
    profile        TEXT,
    origin         TEXT,
    warnings       TEXT
);

CREATE INDEX idx_asset_inferred_profile_history_asset ON asset_inferred_profile_history (asset_id, valid_from);
