package tech.illuin.wombat.engine.workspace;

/**
 * A workspace that does not exist.
 */
public class UnknownWorkspaceException extends RuntimeException
{
    public UnknownWorkspaceException(String workspaceId)
    {
        super("Unknown workspace: " + workspaceId);
    }
}
