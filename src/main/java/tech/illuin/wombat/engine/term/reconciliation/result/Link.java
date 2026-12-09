package tech.illuin.wombat.engine.term.reconciliation.result;

import tech.illuin.wombat.core.term.VariantRelation;

import java.util.Objects;

/**
 * A term's link to an anchor.
 *
 * @param term      as written
 * @param kind      {@link Kind#SAME} for the same thing, {@link Kind#VARIANT} for a variant of it
 * @param relation  a variant's relation, e.g. {@code snapshot}, {@code offering}; null for the same thing
 * @param rule      the id of the rule that placed it
 * @param why       what that rule says of it, empty when nothing
 * @param joinedBy  the id of the rule that joined the term to its group, when another; null otherwise
 * @param joinedWhy what that rule says of it, null when none
 */
public record Link(
    String term,
    Kind kind,
    VariantRelation relation,
    String rule,
    String why,
    String joinedBy,
    String joinedWhy
) {
    public Link
    {
        Objects.requireNonNull(term, "term cannot be null");
        Objects.requireNonNull(kind, "kind cannot be null");
        Objects.requireNonNull(rule, "rule cannot be null");
        why = why == null ? "" : why;
    }

    public boolean same()
    {
        return this.kind == Kind.SAME;
    }

    public enum Kind
    {
        SAME,
        VARIANT,
    }
}
