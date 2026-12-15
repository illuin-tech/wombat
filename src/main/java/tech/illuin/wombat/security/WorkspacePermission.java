package tech.illuin.wombat.security;

import java.util.Objects;

/**
 * A permission held in one named workspace, or in every one.
 *
 * @param workspace {@code null} for every named workspace; the default workspace's permissions are the instance's, see
 *                  {@link Grants#instance()}
 */
public record WorkspacePermission(Permission permission, String workspace)
{
    public WorkspacePermission
    {
        Objects.requireNonNull(permission, "permission cannot be null");
    }

    /** Held in every named workspace, e.g. by admins. */
    public static WorkspacePermission inEvery(Permission permission)
    {
        return new WorkspacePermission(permission, null);
    }

    public static WorkspacePermission in(String workspace, Permission permission)
    {
        return new WorkspacePermission(permission, Objects.requireNonNull(workspace, "workspace cannot be null"));
    }

    public boolean isInEvery()
    {
        return this.workspace == null;
    }

    /**
     * @param workspace a named workspace
     */
    public boolean appliesTo(String workspace)
    {
        return this.workspace == null || this.workspace.equals(workspace);
    }
}
