package tech.illuin.wombat.persistence.backend.api.repository;

import jakarta.persistence.TypedQuery;

/**
 * The rows of a listing to return: from {@code offset}, {@code limit} at most, every one when {@code limit} is null.
 */
public record Slice(int offset, Integer limit)
{
    public static final Slice ALL = new Slice(0, null);

    public <T> TypedQuery<T> apply(TypedQuery<T> query)
    {
        query.setFirstResult(this.offset);
        if (this.limit != null)
            query.setMaxResults(this.limit);
        return query;
    }
}
