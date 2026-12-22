-- An asset's settings move under `settings`: every key other than its identity's and `profile` was one. Legacy keys a
-- settings record ignores move along, and `name`, which the asset row holds in its own column, goes.
UPDATE assets
   SET properties = CASE
       WHEN json_remove(properties, '$.id', '$.environmentId', '$."environment-id"', '$.type', '$.profile', '$.name') = '{}'
       THEN json_object(
           'id', json_extract(properties, '$.id'),
           'environmentId', COALESCE(json_extract(properties, '$.environmentId'), json_extract(properties, '$."environment-id"')),
           'type', json_extract(properties, '$.type'),
           'profile', json(json_extract(properties, '$.profile'))
       )
       ELSE json_object(
           'id', json_extract(properties, '$.id'),
           'environmentId', COALESCE(json_extract(properties, '$.environmentId'), json_extract(properties, '$."environment-id"')),
           'type', json_extract(properties, '$.type'),
           'profile', json(json_extract(properties, '$.profile')),
           'settings', json(json_remove(properties, '$.id', '$.environmentId', '$."environment-id"', '$.type', '$.profile', '$.name'))
       )
   END
 WHERE json_type(properties, '$.settings') IS NULL;

UPDATE simulation_assets
   SET properties = CASE
       WHEN json_remove(properties, '$.id', '$.environmentId', '$."environment-id"', '$.type', '$.profile', '$.name') = '{}'
       THEN json_object(
           'id', json_extract(properties, '$.id'),
           'environmentId', COALESCE(json_extract(properties, '$.environmentId'), json_extract(properties, '$."environment-id"')),
           'type', json_extract(properties, '$.type'),
           'profile', json(json_extract(properties, '$.profile'))
       )
       ELSE json_object(
           'id', json_extract(properties, '$.id'),
           'environmentId', COALESCE(json_extract(properties, '$.environmentId'), json_extract(properties, '$."environment-id"')),
           'type', json_extract(properties, '$.type'),
           'profile', json(json_extract(properties, '$.profile')),
           'settings', json(json_remove(properties, '$.id', '$.environmentId', '$."environment-id"', '$.type', '$.profile', '$.name'))
       )
   END
 WHERE json_type(properties, '$.settings') IS NULL;

-- The audit's snapshots hold the asset under `data`: each is compared with the one before to tell what a change did
UPDATE asset_config_history
   SET snapshot = json_set(snapshot, '$.data', CASE
       WHEN json_remove(json_extract(snapshot, '$.data'), '$.id', '$.environmentId', '$."environment-id"', '$.type', '$.profile', '$.name') = '{}'
       THEN json_object(
           'id', json_extract(snapshot, '$.data.id'),
           'environmentId', COALESCE(json_extract(snapshot, '$.data.environmentId'), json_extract(snapshot, '$.data."environment-id"')),
           'type', json_extract(snapshot, '$.data.type'),
           'profile', json(json_extract(snapshot, '$.data.profile'))
       )
       ELSE json_object(
           'id', json_extract(snapshot, '$.data.id'),
           'environmentId', COALESCE(json_extract(snapshot, '$.data.environmentId'), json_extract(snapshot, '$.data."environment-id"')),
           'type', json_extract(snapshot, '$.data.type'),
           'profile', json(json_extract(snapshot, '$.data.profile')),
           'settings', json(json_remove(json_extract(snapshot, '$.data'), '$.id', '$.environmentId', '$."environment-id"', '$.type', '$.profile', '$.name'))
       )
   END)
 WHERE json_type(snapshot, '$.data') = 'object'
   AND json_type(snapshot, '$.data.settings') IS NULL;
