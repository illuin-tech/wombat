package tech.illuin.wombat.engine.term.reconciliation.result;

import java.util.List;
import java.util.Map;

/**
 * What a run made of the terms of one format.
 *
 * @param anchors  the anchors, by key
 * @param unlinked the terms no anchor holds, by reason, e.g. {@code excluded} or {@code single-vocabulary group}
 * @param traces   each rule of the pipeline, in order, with what it applied to
 * @param flags    what the rules found worth a look
 */
public record FormatResult(
    List<Anchor> anchors,
    Map<String, List<Unlinked>> unlinked,
    List<RuleTrace> traces,
    List<Flag> flags
) {
    public FormatResult
    {
        anchors = List.copyOf(anchors);
        flags = List.copyOf(flags);
    }
}
