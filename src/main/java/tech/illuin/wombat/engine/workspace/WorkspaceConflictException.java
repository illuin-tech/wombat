package tech.illuin.wombat.engine.workspace;

import tech.illuin.wombat.engine.workspace.model.Moved;

public class WorkspaceConflictException extends RuntimeException
{
    private final Moved joint;

    public WorkspaceConflictException(String message)
    {
        this(message, null);
    }

    /**
     * @param joint the move to offer instead, which would go through as is; {@code null} when there is none
     */
    public WorkspaceConflictException(String message, Moved joint)
    {
        super(message);
        this.joint = joint;
    }

    public Moved joint()
    {
        return this.joint;
    }
}
