package tech.illuin.wombat.persistence.backend.api.repository;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A JPQL condition on the alias {@code e}, built clause by clause with its joins and parameters: a null, blank or empty
 * input adds nothing.
 */
public final class Where
{
    private final List<String> joins = new ArrayList<>();
    private final List<String> clauses = new ArrayList<>();
    private final Map<String, Object> parameters = new HashMap<>();

    /**
     * @param join an entity join, e.g. {@code LEFT JOIN UserEntity owner ON owner.id = e.ownerId}, to match a related
     *             column; it must reach one row at most, or the count and the slices would repeat entities
     */
    public Where join(String join)
    {
        this.joins.add(join);
        return this;
    }

    public Where and(String clause)
    {
        this.clauses.add("(" + clause + ")");
        return this;
    }

    /**
     * @param value bound as {@code name}; the clause is left out when null
     */
    public Where and(String clause, String name, Object value)
    {
        if (value == null)
            return this;
        this.parameters.put(name, value);
        return this.and(clause);
    }

    /**
     * Keeps the rows of a workspace: {@code e.workspaceId} equals {@code workspaceId}, or is null for the default workspace.
     */
    public Where inWorkspace(String workspaceId)
    {
        if (workspaceId == null)
            return this.and("e.workspaceId IS NULL");
        return this.and("e.workspaceId = :workspaceId", "workspaceId", workspaceId);
    }

    /**
     * Keeps the rows matching one of the alternatives, taking in their joins and parameters; left out when there are none.
     */
    public Where anyOf(Collection<Where> alternatives)
    {
        if (alternatives.isEmpty())
            return this;
        for (Where alternative : alternatives)
        {
            this.joins.addAll(alternative.joins);
            this.parameters.putAll(alternative.parameters);
        }
        return this.and(alternatives.stream().map(Where::condition).collect(Collectors.joining(" OR ")));
    }

    /**
     * Keeps the rows where one of the expressions contains {@code text}, ignoring case and taking {@code %} and {@code _}
     * literally; left out when {@code text} is blank.
     */
    public Where contains(String text, String... expressions)
    {
        if (text == null || text.isBlank())
            return this;
        String name = "text" + this.clauses.size();
        this.parameters.put(name, pattern(text));
        String clause = Arrays.stream(expressions)
            .map(expression -> "LOWER(" + expression + ") LIKE :" + name + " ESCAPE '!'")
            .collect(Collectors.joining(" OR "));
        return this.and(clause);
    }

    String joins()
    {
        return String.join(" ", this.joins);
    }

    String condition()
    {
        return this.clauses.isEmpty() ? "1 = 1" : String.join(" AND ", this.clauses);
    }

    Map<String, Object> parameters()
    {
        return this.parameters;
    }

    /* '!' rather than a backslash: Postgres and SQLite agree on it once declared, and it needs no quoting in Java or JPQL */
    private static String pattern(String text)
    {
        String escaped = text.trim().toLowerCase()
            .replace("!", "!!")
            .replace("%", "!%")
            .replace("_", "!_");
        return "%" + escaped + "%";
    }
}
