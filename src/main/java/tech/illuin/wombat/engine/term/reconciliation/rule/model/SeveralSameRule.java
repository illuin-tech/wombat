package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

/**
 * C1: flags an anchor holding several same terms of one vocabulary, which resolution must choose between.
 */
public final class SeveralSameRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("C1", Stage.CHECK, "Several same in one vocabulary", "Flags an anchor holding several same terms of one vocabulary.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        for (Anchor top : new ArrayList<>(context.anchors))
        {
            List<Anchor> anchors = new ArrayList<>(List.of(top));
            anchors.addAll(top.children);
            for (Anchor anchor : anchors)
            {
                var byVocabulary = anchor.members.stream().filter(Link::same).map(link -> context.byTerm.get(link.term()))
                    .collect(Collectors.groupingBy(Candidate::vocabulary, LinkedHashMap::new, Collectors.toList()));
                byVocabulary.forEach((vocabulary, terms) -> {
                    if (terms.size() > 1)
                        context.flag(INFO.id(), "Several same in one vocabulary", Severity.INFO, terms.size() + " " + vocabulary + " terms are all same in " + anchor.key,
                            terms.stream().map(Candidate::term).toList(), List.of(top.key));
                });
            }
        }
    }
}
