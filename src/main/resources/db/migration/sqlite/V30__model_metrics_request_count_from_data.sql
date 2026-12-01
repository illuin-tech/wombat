-- request_count holds the requests each sample carries in data. Folded rows carry 0 in both and are left as they are.
UPDATE model_metrics SET request_count = CAST(data ->> 'requests' AS INTEGER)
WHERE request_count = 0 AND data ->> 'requests' IS NOT NULL;
