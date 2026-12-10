-- What the latest reconciliation run did, for its report, in rows so that each part of the report reads only what it
-- shows: each rule in the order it ran, what it applied to, and the flags, a row per term or anchor key each is about,
-- position 0 standing for the flag. The rows hold the latest run only, each run replacing them; every run keeps its
-- figures in term_reconciliations.kpis.
CREATE TABLE term_reconciliation_rules
(
    format      TEXT    NOT NULL,
    position    BIGINT  NOT NULL,
    rule        TEXT    NOT NULL,
    name        TEXT    NOT NULL,
    description TEXT    NOT NULL,
    stage       TEXT    NOT NULL,
    settings    TEXT    NOT NULL, -- the parameters it was built with, as a JSON object
    applied     BIGINT  NOT NULL,
    PRIMARY KEY (format, position)
);

CREATE TABLE term_reconciliation_targets
(
    format   TEXT    NOT NULL,
    rule     TEXT    NOT NULL,
    position BIGINT  NOT NULL,
    target   TEXT    NOT NULL,
    why      TEXT    NOT NULL,
    PRIMARY KEY (format, rule, position)
);

CREATE TABLE term_reconciliation_flags
(
    format   TEXT    NOT NULL,
    flag     BIGINT  NOT NULL,
    position BIGINT  NOT NULL,
    rule     TEXT    NOT NULL,
    category TEXT    NOT NULL,
    severity TEXT    NOT NULL,
    note     TEXT    NOT NULL,
    kind     TEXT    NOT NULL, -- term, anchor, or none for a flag about neither
    subject  TEXT    NOT NULL,
    PRIMARY KEY (format, flag, position)
);
CREATE INDEX idx_term_reconciliation_flags_subject ON term_reconciliation_flags (format, subject);

ALTER TABLE term_reconciliations DROP COLUMN rules;
ALTER TABLE term_reconciliations DROP COLUMN flags;
