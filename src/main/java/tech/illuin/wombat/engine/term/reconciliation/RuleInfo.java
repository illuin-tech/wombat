package tech.illuin.wombat.engine.term.reconciliation;

import java.util.Objects;

/**
 * What a rule is, as the reconciliation report shows it.
 *
 * @param id          a short id, unique in its pipeline, e.g. {@code R2a}; links name it as their reason
 * @param stage       the stage it belongs to
 * @param name        a few words, e.g. "Same key and date"
 * @param description what it does, in a sentence or two
 */
public record RuleInfo(
    String id,
    Stage stage,
    String name,
    String description
) {
    public RuleInfo
    {
        Objects.requireNonNull(id, "id cannot be null");
        Objects.requireNonNull(stage, "stage cannot be null");
        Objects.requireNonNull(name, "name cannot be null");
    }
}
