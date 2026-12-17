-- What an asset declared over time, one table per part: a row is written when its part changes, and holds the value
-- from valid_from until the next row of the asset. asset_id is intentionally NOT a foreign key: the history outlives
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

CREATE TABLE asset_settings_history (
    id             INTEGER PRIMARY KEY,
    asset_id       TEXT    NOT NULL,
    environment_id TEXT    NOT NULL,
    asset_type     TEXT    NOT NULL,
    valid_from     INTEGER NOT NULL,
    settings       TEXT    NOT NULL
);

CREATE INDEX idx_asset_settings_history_asset ON asset_settings_history (asset_id, valid_from);

-- The profiles inferred from what an asset declared, e.g. its cluster's nodes, in the core's neutral form. A NULL
-- profile follows an edit of the declared profile or settings: nothing was inferred from them yet.
CREATE TABLE asset_inferred_profile_history (
    id             INTEGER PRIMARY KEY,
    asset_id       TEXT    NOT NULL,
    environment_id TEXT    NOT NULL,
    valid_from     INTEGER NOT NULL,
    profile        TEXT
);

CREATE INDEX idx_asset_inferred_profile_history_asset ON asset_inferred_profile_history (asset_id, valid_from);
