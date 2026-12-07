package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.tools.Quantizations;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * S6: a repo declaring itself a quantization of another author's repo is one only if its name holds the base's
 * ({@code nvidia/Qwen3.8-27B-NVFP4}, not {@code MiniMaxAI/MiniMax-H3-Image-PE}).
 */
public final class QuantizationNamesRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("S6", Stage.SORT, "Quantizations carry their base's name",
        "A term declaring itself a quantization of a term by another author is one only if its name holds the base model's name.");

    /* words a base's name may carry that its quantization drops */
    private static final Set<String> GENERIC = Set.of("it", "instruct", "chat", "base", "hf");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        state.unlike.clear();
        for (Candidate term : context.entries)
        {
            Optional<String> base = Quantizations.declaredBase(term);
            if (base.isEmpty() || author(repo(term.term())).equals(author(repo(base.get()))))
                continue;
            Set<String> words = words(context, term.key());
            if (words.containsAll(words(context, repo(base.get()))))
                continue;
            state.unlike.add(term.term());
            context.flag(INFO.id(), "Declared quantized, other name", Severity.INFO,
                term.term() + " says it quantizes " + base.get() + " but doesn't carry its name: left out of it", List.of(term.term(), base.get()), List.of());
        }
    }

    /* the words of a name, its date and generic words aside */
    private static Set<String> words(RunContext context, String key)
    {
        ModelState state = context.state(ModelState.class);
        return Arrays.stream(state.keys.parse(key.substring(key.lastIndexOf('/') + 1)).norm().split("-"))
            .filter(word -> !word.isEmpty() && !GENERIC.contains(word))
            .collect(Collectors.toSet());
    }

    private static String repo(String term)
    {
        return term.substring(term.indexOf(':') + 1);
    }

    private static String author(String repo)
    {
        return repo.split("/")[0].toLowerCase(Locale.ROOT);
    }
}
