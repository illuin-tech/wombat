package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.UnionGuard.Verdict;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * V2: a vocabulary listing a model both with and without one of {@code words}, in one snapshot, says they are two models
 * ({@code Llama-3.1-8B}, {@code Llama-3.1-8B-Instruct}): their groups are never joined. Only within one snapshot, since
 * {@code Qwen3-235B-A22B-Instruct-2507} is the 2507 update of {@code Qwen3-235B-A22B}.
 */
public final class TunedApartRule implements TermRule
{
    private final Set<String> words;

    private static final RuleInfo INFO = new RuleInfo("V2", Stage.GUARD, "Tuned and base apart",
        "A vocabulary listing a model both with and without one of these words, in one snapshot, says they are two models: their groups are never joined.");
    /** The words of a tuned model's key */
    public static final Set<String> TUNED = Set.of("instruct", "it");

    public TunedApartRule()
    {
        this(TUNED);
    }

    /**
     * @param words what tells a tuned model from its base, e.g. {@code instruct}, {@code it}
     */
    public TunedApartRule(Set<String> words)
    {
        this.words = Set.copyOf(words);
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("words", this.words);
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        Set<List<String>> flagged = new HashSet<>();
        context.guards.add((xs, ys, label) -> {
            for (Candidate x : xs)
            {
                for (Candidate y : ys)
                {
                    if (!this.apart(state, x, y))
                        continue;
                    List<String> pair = x.term().compareTo(y.term()) < 0 ? List.of(x.term(), y.term()) : List.of(y.term(), x.term());
                    if (flagged.add(pair))
                        context.flag(INFO.id(), "Tuned and base apart", Severity.INFO, label + " refused: " + x.vocabulary() + " lists both", List.of(x.term(), y.term()), List.of());
                    return Verdict.REFUSE;
                }
            }
            return Verdict.ALLOW;
        });
    }

    /* one vocabulary listing both forms says they differ; a vocabulary listing one form only says nothing */
    private boolean apart(ModelState state, Candidate x, Candidate y)
    {
        return x.vocabulary().equals(y.vocabulary())
            && state.key(x).sameSnapshot(state.key(y))
            && !state.key(x).norm().equals(state.key(y).norm())
            && this.untuned(state, x).equals(this.untuned(state, y));
    }

    private String untuned(ModelState state, Candidate term)
    {
        return Arrays.stream(state.key(term).norm().split("-", -1)).filter(word -> !this.words.contains(word)).collect(Collectors.joining("-"));
    }
}
