package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext.Placement;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Link.Kind;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * L5: a group made of copies only goes under its model, found by a declared base-model or by its key cut at the first
 * copy word (D5): a variant anchor under the model's top anchor when several vocabularies list it (one level of anchors),
 * otherwise variant terms of the anchor holding the base, a snapshot's included. A copy whose model has no anchor is an
 * anchor of its own when several vocabularies list it.
 */
public final class CopiesUnderModelRule implements TermRule
{
    private final int minVocabularies;

    private static final RuleInfo INFO = new RuleInfo("L5", "Copies under their model",
        "A group made only of copies goes under its model, found by a declared base-model or by its key cut at the "
            + "first copy word: a variant anchor under the model's top anchor when enough vocabularies list it, otherwise "
            + "variant terms of the anchor holding the base. A copy whose model has no anchor is an anchor of its own.");

    /**
     * @param minVocabularies how many vocabularies list a copy for it to get an anchor
     */
    public CopiesUnderModelRule(int minVocabularies)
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
        Map<String, Placement> placements = context.placements();
        Map<String, Placement> byBase = new HashMap<>();
        placements.forEach((term, placement) -> {
            if (placement.link().same())
                byBase.put(state.copies.base(context.byTerm.get(term).key()), placement);
        });
        for (List<Candidate> copies : state.copyGroups)
        {
            Optional<Placement> declared = copies.stream().map(term -> Facts.term(term, "base-model")).flatMap(Optional::stream).findFirst()
                .flatMap(state::rootOf)
                .map(base -> placements.get(base.term()));
            Optional<Placement> placement = declared.or(() -> copies.stream().map(term -> byBase.get(state.copies.base(term.key()))).filter(Objects::nonNull).findFirst());
            VariantRelation relation = VariantRelation.of(RunContext.mostCommon(copies.stream().map(term -> state.copy(term).orElseThrow().key()).toList()));
            boolean several = RunContext.vocabularies(copies) >= this.minVocabularies;
            String key = RunContext.mostCommon(copies.stream().map(term -> state.key(term).shown()).toList());
            if (placement.isEmpty())
            {
                if (!several)
                {
                    context.unlink(INFO.id(), RunContext.UNLINKED_VARIANT, "a " + relation.key() + " copy whose model matches no wombat term",
                        copies.stream().map(Candidate::term).toList());
                    continue;
                }
                Anchor own = new Anchor(key, context.name(copies), relation);
                for (Candidate term : copies)
                    own.members.add(context.link(INFO.id(), term.term(), Kind.SAME, relation.key() + " copy, no model anchor", null));
                context.anchors.add(own);
                context.flag(INFO.id(), "Copy without its model", Severity.INFO, "a " + relation.key() + " copy whose model has no anchor: an anchor of its own",
                    copies.stream().map(Candidate::term).toList(), List.of(own.key));
                continue;
            }
            Anchor top = placement.get().top();
            if (several)
            {
                Anchor child = new Anchor(key, null, relation, INFO.id());
                for (Candidate term : copies)
                    child.members.add(context.link(INFO.id(), term.term(), Kind.SAME, relation.key() + " copy of " + top.key, null));
                top.children.add(child);
            }
            else
                for (Candidate term : copies)
                    placement.get().anchor().members.add(context.link(INFO.id(), term.term(), Kind.VARIANT, relation.key() + " copy of " + placement.get().anchor().key, relation));
        }
    }
}
