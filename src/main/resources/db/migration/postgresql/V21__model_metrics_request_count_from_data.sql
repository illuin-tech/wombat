-- request_count holds the requests each sample carries in data. Folded rows carry 0 in both and are left as they are.
UPDATE model_metrics SET request_count = (data::jsonb ->> 'requests')::bigint
WHERE request_count = 0 AND data::jsonb ->> 'requests' IS NOT NULL;
