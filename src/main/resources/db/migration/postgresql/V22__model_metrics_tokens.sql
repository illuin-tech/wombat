-- Token counts by kind, each null when the row's source does not measure that kind. data holds the same counts under
-- tokens, keyed by kind.
ALTER TABLE model_metrics ALTER COLUMN output_tokens DROP NOT NULL;
ALTER TABLE model_metrics ADD COLUMN input_tokens BIGINT;
ALTER TABLE model_metrics ADD COLUMN cached_input_tokens BIGINT;

UPDATE model_metrics
SET data = ((data::jsonb - 'outputTokens') || jsonb_build_object('tokens', jsonb_build_object('OUTPUT', data::jsonb -> 'outputTokens')))::text
WHERE data::jsonb -> 'outputTokens' IS NOT NULL;
