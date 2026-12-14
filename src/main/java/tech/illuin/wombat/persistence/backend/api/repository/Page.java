package tech.illuin.wombat.persistence.backend.api.repository;

import java.util.List;
import java.util.function.Function;

/**
 * A slice of the rows matching a listing's filters, with how many match in all.
 */
public record Page<T>(List<T> rows, long total)
{
    public <R> Page<R> map(Function<T, R> mapper)
    {
        return new Page<>(this.rows.stream().map(mapper).toList(), this.total);
    }
}
