-- A role on one workspace, granted to a user by an admin: one per user and workspace. Deleting a workspace deletes its
-- grants first.
CREATE TABLE workspace_grants
(
    id           TEXT PRIMARY KEY,
    workspace_id TEXT                     NOT NULL REFERENCES workspaces (id),
    user_id      TEXT                     NOT NULL REFERENCES users (id),
    role         TEXT                     NOT NULL,
    granted_by   TEXT                     NOT NULL REFERENCES users (id),
    granted_at   TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE UNIQUE INDEX idx_workspace_grants_workspace_user ON workspace_grants (workspace_id, user_id);
