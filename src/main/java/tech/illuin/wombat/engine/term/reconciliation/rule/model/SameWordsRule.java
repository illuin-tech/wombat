package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * R2b: two groups whose names are the same words in another order ({@code claude-4.5-sonnet},
 * {@code claude-sonnet-4-5}), or a version written without its dot ({@code gpt-35-turbo}, {@code gpt-3.5-turbo}), join
 * when something else agrees: a release date, prices, a context length or a parameter count.
 */
public final class SameWordsRule implements TermRule
{
    private final boolean digitsRunTogether;

    private static final RuleInfo INFO = new RuleInfo("R2b", Stage.GROUP, "Same words",
        "Join names made of the same words in another order (claude-4.5-sonnet, claude-sonnet-4-5) when one property agrees; "
            + "a version written without its dot reads as the same words (gpt-35-turbo, gpt-3.5-turbo).");

    public SameWordsRule()
    {
        this(true);
    }

    /**
     * @param digitsRunTogether whether a version's digits written together read as the same words
     */
    public SameWordsRule(boolean digitsRunTogether)
    {
        this.digitsRunTogether = digitsRunTogether;
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("digits-run-together", this.digitsRunTogether);
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        Map<String, Set<String>> byWords = new LinkedHashMap<>();
        for (List<Candidate> group : context.rootGroups())
            byWords.computeIfAbsent(this.words(state.key(group.getFirst()).norm()), words -> new LinkedHashSet<>()).add(context.groups.find(group.getFirst().term()));
        for (Set<String> roots : byWords.values())
        {
            if (roots.size() != 2)
                continue;
            List<String> pair = new ArrayList<>(roots);
            List<Candidate> first = context.members.get(pair.get(0));
            List<Candidate> second = context.members.get(pair.get(1));
            /* the same names in both groups is R2's business */
            if (norms(state, first).equals(norms(state, second)))
                continue;
            Candidate x = null;
            Candidate y = null;
            List<String> agreeing = List.of();
            for (Candidate a : first)
            {
                for (Candidate b : second)
                {
                    List<String> agree = state.evidence.corroborations(a, b);
                    if (!agree.isEmpty() && agree.size() > agreeing.size())
                    {
                        x = a;
                        y = b;
                        agreeing = agree;
                    }
                }
            }
            String why = String.join(" and ", agreeing);
            if (x != null && context.union(x, y, INFO.id(), why + " agree"))
                context.flag(INFO.id(), "Same words (R2b)", Severity.INFO, "joined on the same words, " + why + " agreeing", List.of(x.term(), y.term()), List.of());
        }
    }

    /* the words of a name, sorted: a version's digit runs joined when they run together */
    private String words(String norm)
    {
        List<String> words = new ArrayList<>();
        boolean digits = false;
        for (String word : norm.split("-", -1))
        {
            boolean number = !word.isEmpty() && word.chars().allMatch(Character::isDigit);
            if (this.digitsRunTogether && number && digits)
                words.set(words.size() - 1, words.getLast() + word);
            else
                words.add(word);
            digits = number;
        }
        return String.join(" ", new ArrayList<>(words.stream().filter(word -> !word.isEmpty()).sorted().toList()));
    }

    private static Set<String> norms(ModelState state, List<Candidate> group)
    {
        Set<String> norms = new TreeSet<>();
        group.forEach(term -> norms.add(state.key(term).norm()));
        return norms;
    }
}
