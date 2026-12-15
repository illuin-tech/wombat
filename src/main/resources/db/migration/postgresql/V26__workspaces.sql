-- Workspaces govern the environments and simulations of one namespace: an entity without a workspace is in the
-- default workspace. A workspace is deleted only once empty, and its soft-deleted environments are let go first.
CREATE TABLE workspaces
(
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL,
    description TEXT,
    icon        TEXT,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

ALTER TABLE environments ADD COLUMN workspace_id TEXT REFERENCES workspaces (id);
ALTER TABLE simulations ADD COLUMN workspace_id TEXT REFERENCES workspaces (id);
CREATE INDEX idx_environments_workspace ON environments (workspace_id);
CREATE INDEX idx_simulations_workspace ON simulations (workspace_id);
