package tech.illuin.wombat.engine.term.reconciliation.result;

import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import java.util.Map;

/**
 * What a rule applied to in a run.
 *
 * @param info     the rule
 * @param stage    the stage its pipeline put it in
 * @param settings the parameters it was built with
 * @param targets  the terms and anchor keys it applied to, each with what it says of it (empty when nothing), in order
 */
public record RuleTrace(
    RuleInfo info,
    Stage stage,
    Map<String, Object> settings,
    Map<String, String> targets
) {
    public int applied()
    {
        return this.targets.size();
    }
}
