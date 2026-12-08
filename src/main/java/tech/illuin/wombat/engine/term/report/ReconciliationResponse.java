package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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
     * @param stages in the order they ran, each with its rules
     */
    public record Pipeline(String format, List<PipelineStage> stages)
    {
        /**
         * @param traces the rules of a run, in the order they ran
         */
        public static Pipeline of(String format, List<RuleTrace> traces)
        {
            Map<Stage, List<Rule>> stages = traces.stream()
                .collect(Collectors.groupingBy(RuleTrace::stage, LinkedHashMap::new, Collectors.mapping(Rule::of, Collectors.toList())));
            return new Pipeline(format, stages.entrySet().stream().map(stage -> PipelineStage.of(stage.getKey(), stage.getValue())).toList());
        }
    }

    /**
     * @param stage       the stage
     * @param label       its name, e.g. "Sort"
     * @param description what its rules do
     * @param rules       in the order they ran
     */
    public record PipelineStage(Stage stage, String label, String description, List<Rule> rules)
    {
        public static PipelineStage of(Stage stage, List<Rule> rules)
        {
            return new PipelineStage(stage, stage.label(), stage.description(), rules);
        }
    }

    /**
     * @param id          a short id, e.g. {@code R2a}, which links name as their reason
     * @param name        a few words
     * @param description what it does
     * @param settings    the parameters it ran with
     * @param applied     how many terms and anchors it applied to
     */
    public record Rule(String id, String name, String description, Map<String, Object> settings, int applied)
    {
        public static Rule of(RuleTrace trace)
        {
            return new Rule(trace.info().id(), trace.info().name(), trace.info().description(), trace.settings(), trace.applied());
        }
    }
}
