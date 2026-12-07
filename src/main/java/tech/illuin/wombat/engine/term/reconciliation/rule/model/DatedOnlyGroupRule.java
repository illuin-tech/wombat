package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;

import java.util.List;

/**
 * L2: a group whose models all carry one date is that snapshot, keyed with its date as written, rather than a model
 * anchor named without it: it doesn't borrow the name of an older model.
 */
public final class DatedOnlyGroupRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("L2", Stage.LINK, "Dated-only group is a snapshot",
        "A group of dated terms with a single date is that snapshot, keyed with its date, rather than a model anchor named without it.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        for (Anchor anchor : context.anchors)
        {
            List<Candidate> models = state.modelsOf.get(anchor);
            if (models.isEmpty() || models.stream().anyMatch(term -> state.key(term).date() == null)
                || models.stream().map(term -> state.key(term).date().raw()).distinct().count() != 1)
                continue;
            anchor.key = RunContext.mostCommon(models.stream().map(term -> state.keys.written(term.key())).toList());
            for (Candidate term : models)
                anchor.members.add(context.link(INFO.id(), term.term(), Kind.SAME, state.key(term).date().raw(), null));
            context.placed.add(anchor);
        }
    }
}
