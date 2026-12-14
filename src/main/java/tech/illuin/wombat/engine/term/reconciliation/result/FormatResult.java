package tech.illuin.wombat.engine.term.reconciliation.result;

import java.util.List;

/**
 * What a run made of the terms of one format.
 *
 * @param anchors  the anchors, by key
 * @param traces   each rule of the pipeline, in order, with what it applied to
 * @param flags    what the rules found worth a look, the terms they left unlinked among them
 */
public record FormatResult(
    List<Anchor> anchors,
    List<RuleTrace> traces,
    List<Flag> flags
) {
    public FormatResult
    {
        anchors = List.copyOf(anchors);
        flags = List.copyOf(flags);
    }
}
