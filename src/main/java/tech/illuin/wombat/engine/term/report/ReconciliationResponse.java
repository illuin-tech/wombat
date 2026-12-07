package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;

import java.util.List;
import java.util.Map;

/**
 * The latest reconciliation run, as its report shows it.
 *
 * @param run       when it ran, what it changed and its figures
 * @param pipelines the rules of each format it ran
 */
public record ReconciliationResponse(RunResponse run, List<Pipeline> pipelines)
{
    /**
     * @param format the term format
     * @param rules  in the order they ran
     */
    public record Pipeline(String format, List<Rule> rules) {}

    /**
     * @param id          a short id, e.g. {@code R2a}, which links name as their reason
     * @param stage       its stage
     * @param name        a few words
     * @param description what it does
     * @param settings    the parameters it ran with
     * @param applied     how many terms and anchors it applied to
     */
    public record Rule(String id, Stage stage, String name, String description, Map<String, Object> settings, int applied)
    {
        public static Rule of(RuleTrace trace)
        {
            return new Rule(trace.info().id(), trace.info().stage(), trace.info().name(), trace.info().description(), trace.settings(), trace.applied());
        }
    }
}
