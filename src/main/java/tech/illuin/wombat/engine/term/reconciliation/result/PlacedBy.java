package tech.illuin.wombat.engine.term.reconciliation.result;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * A rule that placed a link, with what it says of it: a link keeps those of the rule that joined its term to its group,
 * then of the one that placed it, as {@code term_links.reason} writes them, e.g. {@code R2 · L4 the model}.
 *
 * @param rule the rule's id, e.g. {@code L4}
 * @param why  what it says, empty when nothing
 */
public record PlacedBy(String rule, String why)
{
    private static final String SEPARATOR = " · ";

    public PlacedBy
    {
        Objects.requireNonNull(rule, "rule cannot be null");
        why = why == null ? "" : why;
    }

    /**
     * @return {@code placed} as {@code term_links.reason} keeps them
     */
    public static String write(List<PlacedBy> placed)
    {
        return placed.stream().map(by -> by.why.isEmpty() ? by.rule : by.rule + " " + by.why).collect(Collectors.joining(SEPARATOR));
    }

    /**
     * @return the rules {@code reason} names, in order; none for a blank one
     */
    public static List<PlacedBy> read(String reason)
    {
        if (reason == null || reason.isBlank())
            return List.of();
        return Arrays.stream(reason.split(SEPARATOR))
            .map(part -> {
                int space = part.indexOf(' ');
                return space < 0 ? new PlacedBy(part, "") : new PlacedBy(part.substring(0, space), part.substring(space + 1));
            })
            .toList();
    }
}
