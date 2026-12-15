package tech.illuin.wombat.endpoint.response;

import jakarta.ws.rs.core.MediaType;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import tech.illuin.wombat.engine.workspace.WorkspaceConflictException;

import static jakarta.ws.rs.core.Response.status;

/**
 * Serves why a workspace operation was refused in the {@link Response} envelope, with the joint move to offer instead,
 * when there is one, in {@code status.metadata.joint}.
 */
public class WorkspaceConflictResponseMapper
{
    public static final String JOINT = "joint";

    @ServerExceptionMapper
    public jakarta.ws.rs.core.Response mapWorkspaceConflictException(WorkspaceConflictException exception)
    {
        Response<Void> body = Response.status(exception.getMessage());
        if (exception.joint() != null)
            body.set(JOINT, exception.joint());
        return status(jakarta.ws.rs.core.Response.Status.CONFLICT)
            .type(MediaType.APPLICATION_JSON)
            .entity(body)
            .build();
    }
}
