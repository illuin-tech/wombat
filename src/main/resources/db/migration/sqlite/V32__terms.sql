-- The terms the modules list, and the wombat terms generated from them (term reconciliation). term_links names
-- terms without foreign keys, as SQLite runs with them off: the reconciliation keeps them consistent itself.
CREATE TABLE terms
(
    format          TEXT NOT NULL,
    term            TEXT NOT NULL,
    vocabulary      TEXT NOT NULL,
    term_key        TEXT NOT NULL,
    name            TEXT,
    metadata        TEXT NOT NULL,
    first_listed_at INTEGER NOT NULL,
    listed_at       INTEGER,
    unlisted_at     INTEGER,
    PRIMARY KEY (format, term)
);

CREATE INDEX idx_terms_format_vocabulary ON terms (format, vocabulary);
-- resolution's fallback matches a key ignoring case (D10)
CREATE INDEX idx_terms_key ON terms (lower(term_key));

CREATE TABLE term_links
(
    format    TEXT NOT NULL,
    term      TEXT NOT NULL,
    head      TEXT NOT NULL,
    kind      TEXT NOT NULL,
    relation  TEXT,
    matcher   TEXT NOT NULL,
    reason    TEXT NOT NULL,
    linked_at INTEGER NOT NULL,
    PRIMARY KEY (format, term)
);

CREATE INDEX idx_term_links_head ON term_links (format, head);

CREATE TABLE term_vocabularies
(
    vocabulary   TEXT PRIMARY KEY,
    module       TEXT NOT NULL,
    refreshed_at INTEGER,
    failed_at    INTEGER,
    error        TEXT
);

CREATE TABLE term_reconciliations
(
    started_at  INTEGER PRIMARY KEY,
    finished_at INTEGER,
    added       INTEGER,
    moved       INTEGER,
    dropped     INTEGER,
    retired     INTEGER,
    error       TEXT
);

CREATE TABLE term_retired_keys
(
    format     TEXT NOT NULL,
    term       TEXT NOT NULL,
    successor  TEXT NOT NULL,
    retired_at INTEGER NOT NULL,
    PRIMARY KEY (format, term)
);

CREATE TABLE term_reconciliation_lock
(
    id           INTEGER PRIMARY KEY,
    owner        TEXT,
    locked_until INTEGER
);

INSERT INTO term_reconciliation_lock (id) VALUES (1);
