package tech.illuin.wombat.engine.context.environment.model;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The environments a listing shows: those whose id, name or description contains {@code query}, and which have one of
 * {@code statuses}; either is left out when empty.
 */
public record EnvironmentFilter(String query, Set<Status> statuses)
{
    public EnvironmentFilter
    {
        query = query == null || query.isBlank() ? null : query;
        statuses = Set.copyOf(statuses);
    }

    /**
     * @throws IllegalArgumentException when a status is not one
     */
    public static EnvironmentFilter of(String query, List<String> statuses)
    {
        Set<Status> parsed = EnumSet.noneOf(Status.class);
        if (statuses != null)
            for (String status : statuses)
                parsed.add(Status.of(status));
        return new EnvironmentFilter(query, parsed);
    }

    /** An environment is active or disabled, and may also be provisioned. */
    public enum Status
    {
        ACTIVE,
        DISABLED,
        PROVISIONED;

        static Status of(String value)
        {
            try {
                return valueOf(value.toUpperCase(Locale.ROOT));
            }
            catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Not an environment status: " + value);
            }
        }
    }
}
