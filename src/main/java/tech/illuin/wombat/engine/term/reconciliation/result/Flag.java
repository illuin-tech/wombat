package tech.illuin.wombat.engine.term.reconciliation.result;

import java.util.List;

/**
 * Something a rule found worth a look, e.g. a veto that kept two groups apart.
 *
 * @param rule     the id of the rule raising it
 * @param category a few words, e.g. "Veto"
 * @param severity how much it matters
 * @param note     what it says
 * @param terms    the terms it is about, empty when it is about anchors
 * @param anchors  the keys of the anchors it is about, empty when none
 */
public record Flag(
    String rule,
    String category,
    Severity severity,
    String note,
    List<String> terms,
    List<String> anchors
) {
    public Flag
    {
        terms = terms == null ? List.of() : List.copyOf(terms);
        anchors = anchors == null ? List.of() : List.copyOf(anchors);
    }

    public enum Severity
    {
        INFO,
        WARN,
    }
}
