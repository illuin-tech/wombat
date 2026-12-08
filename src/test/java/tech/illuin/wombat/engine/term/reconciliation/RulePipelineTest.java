package tech.illuin.wombat.engine.term.reconciliation;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.engine.term.reconciliation.UnionGuard.Verdict;
import tech.illuin.wombat.engine.term.reconciliation.result.RuleTrace;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RulePipelineTest
{
    @Test
    void apply_runsTheRulesInOrder_andTracesWhatEachAppliedTo()
    {
        List<String> ran = new ArrayList<>();
        RunContext context = context("hf:Qwen/Qwen3-32B", "modelsdev:alibaba/qwen3-32b");

        new RulePipeline(Map.of(
            Stage.LINK, List.of(rule("C", context1 -> ran.add("C"))),
            Stage.GROUP, List.of(
                rule("A", context1 -> {
                    ran.add("A");
                    context1.hit("A", "hf:Qwen/Qwen3-32B", "first");
                    context1.hit("A", "hf:Qwen/Qwen3-32B", "kept once");
                }),
                rule("B", context1 -> ran.add("B"))
            )
        ), List.of()).apply(context);

        assertEquals(List.of("A", "B", "C"), ran);
        assertEquals(List.of(Stage.GROUP, Stage.GROUP, Stage.LINK), context.traces().stream().map(RuleTrace::stage).toList());
        assertEquals(Map.of("hf:Qwen/Qwen3-32B", "first"), context.traces().getFirst().targets());
        assertEquals(0, context.traces().get(1).applied());
    }

    @Test
    void union_asksTheGuardsInOrder_theFirstRefusingKeepsTheGroupsApart()
    {
        RunContext context = context("hf:Qwen/Qwen3-32B", "modelsdev:alibaba/qwen3-32b", "openrouter:qwen/qwen3-32b");
        context.roots = new ArrayList<>(context.entries);
        context.entries.forEach(term -> context.members.put(term.term(), new ArrayList<>(List.of(term))));
        context.register(Map.of(Stage.GROUP, List.of(rule("G", ignored -> {}))));
        context.guards.add((a, b, label) -> a.stream().anyMatch(term -> term.vocabulary().equals("openrouter")) || b.stream().anyMatch(term -> term.vocabulary().equals("openrouter")) ? Verdict.REFUSE : Verdict.ALLOW);

        assertTrue(context.union(context.byTerm.get("hf:Qwen/Qwen3-32B"), context.byTerm.get("modelsdev:alibaba/qwen3-32b"), "G", "same"));
        assertFalse(context.union(context.byTerm.get("hf:Qwen/Qwen3-32B"), context.byTerm.get("openrouter:qwen/qwen3-32b"), "G", "same"));
        assertEquals(2, context.rootGroups().size());
        assertEquals(new RunContext.Reason("G", "same"), context.reasons.get("modelsdev:alibaba/qwen3-32b"));
    }

    /* the state a pipeline's rules share, e.g. the models', is attached before they run */
    @Test
    void apply_attachesThePipelinesStates_whichItsRulesRead()
    {
        RunContext context = context("hf:Qwen/Qwen3-32B");
        List<Integer> seen = new ArrayList<>();

        new RulePipeline(Map.of(Stage.GROUP, List.of(rule("A", context1 -> seen.add(context1.state(Counted.class).terms())))), List.of(entries -> new Counted(entries.size()))).apply(context);

        assertEquals(List.of(1), seen);
        assertThrows(IllegalStateException.class, () -> context.state(Unattached.class));
    }

    @Test
    void rulePipeline_rejectsTwoRulesOfOneId()
    {
        assertThrows(IllegalArgumentException.class, () -> new RulePipeline(Map.of(Stage.GROUP, List.of(rule("A", ignored -> {})), Stage.LINK, List.of(rule("A", ignored -> {}))), List.of()));
    }

    private static RunContext context(String... terms)
    {
        List<Candidate> candidates = new ArrayList<>();
        for (String term : terms)
            candidates.add(new Candidate(TermEntry.of(ModelId.of(term))));
        return new RunContext(candidates, List.of());
    }

    private static TermRule rule(String id, Consumer<RunContext> apply)
    {
        return new TermRule()
        {
            @Override
            public RuleInfo info()
            {
                return new RuleInfo(id, "Rule " + id, "");
            }

            @Override
            public void apply(RunContext context)
            {
                apply.accept(context);
            }
        };
    }

    /** A state counting the run's terms */
    private record Counted(int terms) implements PipelineState {}

    /* a state no pipeline attaches */
    private record Unattached() implements PipelineState {}
}
