package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ModelState.Structural;
import tech.illuin.wombat.engine.term.reconciliation.tools.Facts;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * R1: a term naming another's id joins it. A {@code huggingface-id} joins that repo; a {@code provider-model-id} joins
 * the terms of other vocabularies with that key, moving aliases aside; an offering's {@code provider-model-id}, when it
 * has an author ({@code author/name}), joins its base model to them, since a bare id is the host's own alias (OpenModels
 * serves {@code openai/gpt-4} as {@code gpt-4-turbo-2024-04-09}).
 */
public final class DeclaredIdentityRule implements TermRule
{
    private final boolean huggingfaceId;
    private final boolean providerModelId;
    private final boolean offeringId;

    private static final RuleInfo INFO = new RuleInfo("R1", Stage.GROUP, "Declared identity",
        "A term naming another's id joins it: a huggingface-id joins that hf repo; a provider-model-id joins the terms of other "
            + "vocabularies with that key (moving aliases aside); an offering's provider-model-id, when it has an author (author/name), "
            + "joins its base model to them.");

    public DeclaredIdentityRule()
    {
        this(true, true, true);
    }

    /**
     * @param huggingfaceId   whether a huggingface-id joins its repo
     * @param providerModelId whether a provider-model-id joins the terms with that key
     * @param offeringId      whether an offering's provider-model-id joins its base model
     */
    public DeclaredIdentityRule(boolean huggingfaceId, boolean providerModelId, boolean offeringId)
    {
        this.huggingfaceId = huggingfaceId;
        this.providerModelId = providerModelId;
        this.offeringId = offeringId;
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("huggingface-id", this.huggingfaceId, "provider-model-id", this.providerModelId, "offering-id", this.offeringId);
    }

    @Override
    public void apply(RunContext context)
    {
        ModelState state = context.state(ModelState.class);
        for (Candidate term : context.roots)
        {
            if (this.huggingfaceId)
                Facts.term(term, "huggingface-id").map(id -> context.termLower.get(id.toLowerCase(Locale.ROOT))).ifPresent(repo -> bridge(context, term, repo, "huggingface-id"));
            Optional<String> id = Facts.text(term, "provider-model-id");
            if (this.providerModelId && id.isPresent() && !state.keys.moving(id.get()))
                for (Candidate named : context.keyLower.getOrDefault(id.get().toLowerCase(Locale.ROOT), List.of()))
                    if (!named.vocabulary().equals(term.vocabulary()))
                        bridge(context, term, named, "provider-model-id");
        }
        if (!this.offeringId)
            return;
        for (Structural variant : state.structural.values())
        {
            Optional<String> id = Facts.text(variant.term(), "provider-model-id");
            /* a host's bare id is its own alias, which may name another model */
            if (variant.relation() != VariantRelation.OFFERING || id.isEmpty() || !id.get().contains("/"))
                continue;
            for (Candidate named : context.keyLower.getOrDefault(id.get().toLowerCase(Locale.ROOT), List.of()))
            {
                Candidate base = context.byTerm.get(variant.base());
                Optional<Candidate> model = named.vocabulary().equals(variant.term().vocabulary()) ? Optional.empty() : state.rootOf(named.term());
                if (base != null && model.isPresent() && base != model.get())
                    context.union(base, model.get(), INFO.id(), "provider-model-id of an offering");
            }
        }
    }

    private static void bridge(RunContext context, Candidate term, Candidate target, String why)
    {
        ModelState state = context.state(ModelState.class);
        Optional<Candidate> model = state.rootOf(target.term());
        if (model.isEmpty() || model.get() == term || !context.union(term, model.get(), INFO.id(), why))
            return;
        state.declared.add(List.of(term.term(), model.get().term()));
        if (!state.key(term).norm().equals(state.key(model.get()).norm()))
            context.flag(INFO.id(), "Bridge across names", Severity.INFO, "R1 " + why + " joins names that normalise apart", List.of(term.term(), model.get().term()), List.of());
    }
}
