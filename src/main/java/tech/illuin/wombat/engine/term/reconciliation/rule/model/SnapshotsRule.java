package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey.KeyDate;
import tech.illuin.wombat.engine.term.reconciliation.tools.UnionFind;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * L3: a dated model is a snapshot (D7). Terms of one date, or joined by R1, are one snapshot: a variant anchor when
 * enough vocabularies list it, otherwise snapshot variants of the model. A partial date takes the full date of a term of
 * the group that fits it, or its own release date.
 */
public final class SnapshotsRule implements TermRule
{
    private final int minVocabularies;

    private static final RuleInfo INFO = new RuleInfo("L3", Stage.LINK, "Snapshots",
        "A dated term is a snapshot. Terms of one date, or joined by R1, are one snapshot: a variant anchor (snapshot) when enough vocabularies list it, otherwise snapshot variants of the model.");

    /**
     * @param minVocabularies how many vocabularies list a snapshot for it to get a variant anchor
     */
    public SnapshotsRule(int minVocabularies)
    {
        this.minVocabularies = minVocabularies;
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("min-vocabularies", this.minVocabularies);
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        for (Anchor anchor : context.anchors)
        {
            if (context.placed.contains(anchor))
                continue;
            List<Candidate> models = state.modelsOf.get(anchor);
            Set<String> fulls = new LinkedHashSet<>();
            for (Candidate term : models)
            {
                if (state.key(term).date() != null && state.key(term).date().full() != null)
                    fulls.add(state.key(term).date().full());
                released(term).ifPresent(fulls::add);
            }
            List<Candidate> dated = models.stream().filter(term -> state.key(term).date() != null).toList();
            Map<String, String> when = new HashMap<>();
            for (Candidate term : dated)
                when.put(term.term(), when(state, term, fulls));

            UnionFind snapshots = new UnionFind();
            dated.forEach(term -> snapshots.find(term.term()));
            dated.stream().collect(Collectors.groupingBy(term -> when.get(term.term()), LinkedHashMap::new, Collectors.toList()))
                .values()
                .forEach(same -> same.forEach(term -> snapshots.union(same.getFirst().term(), term.term())));
            Set<String> inGroup = dated.stream().map(Candidate::term).collect(Collectors.toSet());
            for (List<String> pair : state.declared)
                if (inGroup.contains(pair.get(0)) && inGroup.contains(pair.get(1)))
                    snapshots.union(pair.get(0), pair.get(1));

            for (List<Candidate> snapshot : dated.stream().collect(Collectors.groupingBy(term -> snapshots.find(term.term()), LinkedHashMap::new, Collectors.toList())).values())
            {
                String date = snapshot.stream().map(term -> when.get(term.term())).filter(full -> full.length() == 8).findFirst()
                    .orElse(state.key(snapshot.getFirst()).date().raw().replace("-", ""));
                if (RunContext.vocabularies(snapshot) >= this.minVocabularies)
                {
                    Anchor child = new Anchor(anchor.key + "-" + date, null, VariantRelation.SNAPSHOT, INFO.id());
                    for (Candidate term : snapshot)
                        child.members.add(context.link(INFO.id(), term.term(), Kind.SAME, "snapshot " + date, null));
                    anchor.children.add(child);
                }
                else
                    for (Candidate term : snapshot)
                        anchor.members.add(context.link(INFO.id(), term.term(), Kind.VARIANT, "dated " + when.get(term.term()), VariantRelation.SNAPSHOT));
            }
        }
    }

    /* the full date a term's date stands for, or the partial date as written when none fits */
    private static String when(ModelState state, Candidate term, Set<String> fulls)
    {
        KeyDate date = state.key(term).date();
        if (date.full() != null)
            return date.full();
        Optional<String> own = released(term).filter(date::fits);
        if (own.isPresent())
            return own.get();
        List<String> fitting = fulls.stream().filter(date::fits).toList();
        if (fitting.size() == 1)
            return fitting.getFirst();
        return date.monthDay() != null ? "--" + date.monthDay() : "20" + date.yearMonth();
    }

    private static Optional<String> released(Candidate term)
    {
        return Facts.day(term, "release-date").map(day -> day.replace("-", ""));
    }
}
