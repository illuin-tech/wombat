-- The profiles inferred from a declared one (e.g. from a cluster's nodes) are recorded in asset_profile_history too, so
-- that each part of a range is evaluated with the profile inferred then rather than now:
--   * DECLARED periods hold the profile of the asset's definition, as before;
--   * INFERRED periods hold a profile as the module's profile-resolver recorded it, in its format, which the host does
--     not read, and point to the declared period they were inferred from.
ALTER TABLE asset_profile_history ADD COLUMN kind TEXT NOT NULL DEFAULT 'DECLARED';
ALTER TABLE asset_profile_history ADD COLUMN format TEXT;
ALTER TABLE asset_profile_history ADD COLUMN declared_id INTEGER;

DROP INDEX idx_asset_profile_history_asset;
CREATE INDEX idx_asset_profile_history_asset ON asset_profile_history (asset_id, environment_id, kind, valid_from);
CREATE INDEX idx_asset_profile_history_declared ON asset_profile_history (declared_id);
