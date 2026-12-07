package tech.illuin.wombat.engine.term.reconciliation.result;

import java.util.List;

/**
 * A term a run left unlinked, with what the rules made of it.
 *
 * @param term  as written
 * @param group the other terms the rules grouped it with, empty when none
 * @param rule  the id of the rule that set it aside, else of the one that joined it to its group; null when no rule did
 * @param why   what that rule says of it, null when nothing
 */
public record Unlinked(
    String term,
    List<String> group,
    String rule,
    String why
) {
    public Unlinked
    {
        group = List.copyOf(group);
    }
}
