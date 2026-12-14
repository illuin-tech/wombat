package tech.illuin.wombat.endpoint.response;

import tech.illuin.wombat.persistence.backend.api.repository.Page;

import java.util.List;

public record Response<T>(
    Status status,
    T payload
)
{
    /** The {@code status.metadata} key counting the rows matching a listing's filters, beyond the page returned. */
    public static final String TOTAL = "total";

    public static Response<Void> status(String message)
    {
        return new Response<>(new Status(message), null);
    }

    public static <T> Response<T> success(String message, T payload)
    {
        return new Response<>(new Status(message), payload);
    }

    public static <T> Response<T> success(T payload)
    {
        return new Response<>(new Status("Success"), payload);
    }

    /**
     * @return the page's rows, with how many rows match in {@code status.metadata.total}
     */
    public static <T> Response<List<T>> success(Page<T> page)
    {
        return success(page.rows()).set(TOTAL, page.total());
    }

    public Response<T> set(String key, Object value)
    {
        this.status.set(key, value);
        return this;
    }
}
