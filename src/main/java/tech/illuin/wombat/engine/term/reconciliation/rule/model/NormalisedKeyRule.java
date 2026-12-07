package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

/**
 * R2: terms whose keys are alike once lowercased, author and date removed, {@code _} and {@code .} as {@code -}, are one
 * model; each joins the first of them a guard lets it join.
 */
public final class NormalisedKeyRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("R2", Stage.GROUP, "Normalised key",
        "Terms whose keys are alike once lowercased, author and date removed, _ and . as -, are one model.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        for (List<Candidate> alike : context.roots.stream()
            .collect(Collectors.groupingBy(term -> state.key(term).norm(), LinkedHashMap::new, Collectors.toList()))
            .values())
            for (int i = 1; i < alike.size(); i++)
                for (int j = 0; j < i; j++)
                    if (context.union(alike.get(j), alike.get(i), INFO.id(), ""))
                        break;
    }
}
