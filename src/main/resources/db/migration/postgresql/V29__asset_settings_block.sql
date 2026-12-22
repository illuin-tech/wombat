-- An asset's settings move under `settings`: every key other than its identity's and `profile` was one. Legacy keys a
-- settings record ignores move along, and `name`, which the asset row holds in its own column, goes.
CREATE FUNCTION settings_block(asset JSONB) RETURNS JSONB AS $$
    SELECT CASE WHEN rest = '{}'::jsonb THEN kept ELSE kept || jsonb_build_object('settings', rest) END
    FROM (SELECT
        jsonb_strip_nulls(jsonb_build_object(
            'id', asset -> 'id',
            'environmentId', COALESCE(asset -> 'environmentId', asset -> 'environment-id'),
            'type', asset -> 'type',
            'profile', asset -> 'profile'
        )) AS kept,
        asset - 'id' - 'environmentId' - 'environment-id' - 'type' - 'profile' - 'name' AS rest
    ) parts
$$ LANGUAGE SQL IMMUTABLE;

UPDATE assets
   SET properties = settings_block(properties::jsonb)::text
 WHERE NOT (properties::jsonb ? 'settings');

UPDATE simulation_assets
   SET properties = settings_block(properties::jsonb)::text
 WHERE NOT (properties::jsonb ? 'settings');

-- The audit's snapshots hold the asset under `data`: each is compared with the one before to tell what a change did
UPDATE asset_config_history
   SET snapshot = jsonb_set(snapshot::jsonb, '{data}', settings_block(snapshot::jsonb -> 'data'))::text
 WHERE jsonb_typeof(snapshot::jsonb -> 'data') = 'object'
   AND NOT (snapshot::jsonb -> 'data' ? 'settings');

DROP FUNCTION settings_block(JSONB);
