package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * C3: flags an anchor whose same terms have names sharing few words.
 */
public final class NamesDisagreeRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("C3", Stage.CHECK, "Names disagree", "Flags an anchor whose same terms have names sharing few words.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        for (Anchor anchor : context.anchors)
        {
            List<Candidate> named = context.same(anchor).stream().filter(term -> term.name() != null).toList();
            List<Set<String>> names = named.stream().map(term -> words(term.name())).toList();
            for (int i = 1; i < names.size(); i++)
            {
                Set<String> shared = new HashSet<>(names.getFirst());
                shared.retainAll(names.get(i));
                Set<String> all = new HashSet<>(names.getFirst());
                all.addAll(names.get(i));
                if ((double) shared.size() / all.size() < 0.34)
                {
                    context.flag(INFO.id(), "Names disagree", Severity.INFO, "names share few words", named.stream().map(Candidate::term).toList(), List.of(anchor.key));
                    break;
                }
            }
        }
    }

    /* the words of a name, its author prefix cut ("Anthropic: …") */
    private static Set<String> words(String name)
    {
        return Arrays.stream(name.replaceFirst("^[^:]+:\\s*", "").toLowerCase(Locale.ROOT).split("[^a-z0-9.]+")).filter(word -> !word.isEmpty()).collect(Collectors.toSet());
    }
}
