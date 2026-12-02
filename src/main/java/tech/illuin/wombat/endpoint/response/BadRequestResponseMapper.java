package tech.illuin.wombat.endpoint.response;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.MediaType;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import static jakarta.ws.rs.core.Response.*;

/**
 * Serves the reason an endpoint gives for refusing a request in the {@link Response} envelope, e.g. why an asset's
 * properties are invalid: the default handling answers with an empty body, and clients could only tell that it failed.
 * <p>
 * Only for {@link BadRequestException}: see {@link ViolationResponseMapper} on why none may apply to every
 * {@link jakarta.ws.rs.WebApplicationException}.
 */
public class BadRequestResponseMapper
{
    /* What an exception built with no message holds, which says nothing a client would show */
    private static final String DEFAULT_MESSAGE = "HTTP 400 Bad Request";

    @ServerExceptionMapper
    public jakarta.ws.rs.core.Response mapBadRequestException(BadRequestException exception)
    {
        jakarta.ws.rs.core.Response response = exception.getResponse();
        String message = exception.getMessage();
        if (response.hasEntity() || message == null || message.isBlank() || message.equals(DEFAULT_MESSAGE))
            return response;
        return status(jakarta.ws.rs.core.Response.Status.BAD_REQUEST)
            .type(MediaType.APPLICATION_JSON)
            .entity(Response.status(message))
            .build();
    }
}
