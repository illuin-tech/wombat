-- What the latest reconciliation run did, for its report: each rule with what it applied to, its flags and the terms it
-- left unlinked, as JSON, kept on the latest run only; and each run's figures, kept on every run for the history.
ALTER TABLE term_reconciliations ADD COLUMN rules TEXT;
ALTER TABLE term_reconciliations ADD COLUMN flags TEXT;
ALTER TABLE term_reconciliations ADD COLUMN unlinked TEXT;
ALTER TABLE term_reconciliations ADD COLUMN kpis TEXT;
