package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * R2c: a model whose name starts with its author's joins the model named without the author's leading words, one at a
 * time ({@code meta-llama/Meta-Llama-3-8B} as {@code Llama-3-8B}, as the Hub renamed it).
 */
public final class AuthorAsideRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("R2c", Stage.GROUP, "Author's name aside",
        "A model whose name starts with its author's name joins the model named without the author's leading words (meta-llama/Meta-Llama-3-8B, Llama-3-8B).");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        Map<String, List<Candidate>> byNorm = context.roots.stream().collect(Collectors.groupingBy(term -> state.key(term).norm(), LinkedHashMap::new, Collectors.toList()));
        for (Candidate term : context.roots)
        {
            String[] path = term.key().split(":")[0].split("/");
            String norm = state.key(term).norm();
            if (path.length < 2)
                continue;
            String author = path[path.length - 2].toLowerCase(Locale.ROOT).replace('_', '-').replace('.', '-');
            if (!norm.startsWith(author + "-"))
                continue;
            String[] words = author.split("-");
            for (int i = 1; i <= words.length; i++)
            {
                String aside = String.join("-", List.of(words).subList(0, i));
                List<Candidate> others = byNorm.get(norm.substring(aside.length() + 1));
                if (others == null)
                    continue;
                context.union(term, others.getFirst(), INFO.id(), aside + " aside");
                break;
            }
        }
    }
}
