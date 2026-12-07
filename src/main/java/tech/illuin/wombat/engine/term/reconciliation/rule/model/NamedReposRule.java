package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;
import tech.illuin.wombat.engine.term.reconciliation.tools.Quantizations;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * S5: a repo another term names as a model's weights ({@code huggingface-id}, {@code provider-model-id}) is that model,
 * even when it declares itself a quantization of another repo: Ministral-3-8B-Instruct-2512 ships in fp8, and the Hub
 * calls it a quantization of the Base. A key the copies' pattern matches stays a copy.
 */
public final class NamedReposRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("S5", Stage.SORT, "Named repos are models",
        "A repo another term names as a model's weights (huggingface-id, provider-model-id) is that model, even when it declares itself a quantization of another repo.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        state.named.clear();
        for (Candidate term : context.entries)
        {
            List<Candidate> targets = new ArrayList<>();
            Facts.term(term, "huggingface-id").map(id -> context.termLower.get(id.toLowerCase(Locale.ROOT))).ifPresent(targets::add);
            Facts.text(term, "provider-model-id").map(id -> context.keyLower.getOrDefault(id.toLowerCase(Locale.ROOT), List.of())).ifPresent(targets::addAll);
            for (Candidate repo : targets)
            {
                if (repo == term)
                    continue;
                state.named.add(repo.term());
                if (Quantizations.declaredBase(repo).isPresent())
                    context.hit(INFO.id(), repo.term(), "named by " + term.term());
            }
        }
    }
}
