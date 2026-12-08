package tech.illuin.wombat.engine.term.reconciliation;

import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.AuthorAsideRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.CopiesInGroupRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.CopiesUnderModelRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.DatedOnlyGroupRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.DeclaredIdentityRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.DeclaredQuantizationsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ExcludedRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.KeyClashRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.LargeGroupRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ModelAnchorsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ModelsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.MovingAliasLinkRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.MovingAliasesRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.NamedReposRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.NamesDisagreeRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.NormalisedKeyRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.QuantizationNamesRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.SameKeyAndDateRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.SameWordsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.SeveralSameRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.SnapshotsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.SpreadsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.StructuralRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.StructuralVariantsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.TunedApartRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.UndatedRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.VetoRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.provider.HostingProductsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.provider.ProductVariantsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.provider.ProviderAnchorsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.provider.ProviderKeyRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.provider.ProviderNameRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.provider.ProviderSynonymsRule;
import tech.illuin.wombat.engine.term.reconciliation.rule.model.ModelState;
import tech.illuin.wombat.engine.term.reconciliation.rule.provider.ProviderState;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The structure of the run: a pipeline per term format, its rules stage by stage, each stage's in the order they run,
 * as the reconciliation report shows them. A rule's own settings default in its class; to change what the run does,
 * move a rule, drop it, or build it with other settings here; to add one, write a {@link TermRule} and put it in its
 * stage; to reconcile another format, {@link #register} a pipeline for it. The review tool's {@code rules.mjs} is the
 * reference these follow.
 */
public final class ReconciliationPipelines
{
    private final Map<TermFormat, RulePipeline> pipelines = new LinkedHashMap<>();

    /** How many vocabularies a group spans at least to get an anchor, for every rule minting one */
    public static final int MIN_VOCABULARIES = 2;

    /**
     * Reconciles the terms of {@code format} with {@code pipeline}, in place of any registered before.
     */
    public ReconciliationPipelines register(TermFormat format, RulePipeline pipeline)
    {
        this.pipelines.put(format, pipeline);
        return this;
    }

    /**
     * @return the pipeline of {@code format}, empty for a format nothing reconciles
     */
    public Optional<RulePipeline> of(TermFormat format)
    {
        return Optional.ofNullable(this.pipelines.get(format));
    }

    /**
     * @return the formats reconciled, in the order they were registered
     */
    public Set<TermFormat> formats()
    {
        return this.pipelines.keySet();
    }

    /**
     * @return the pipelines of model providers and models
     */
    public static ReconciliationPipelines standard()
    {
        ProviderKeys keys = new ProviderKeys(true);
        return new ReconciliationPipelines()
            .register(TermFormat.MODEL_PROVIDER_ID, new RulePipeline(
                Map.of(
                    Stage.SORT, List.of(new HostingProductsRule()),
                    Stage.GROUP, List.of(new ProviderSynonymsRule(keys), new ProviderKeyRule(keys), new ProviderNameRule()),
                    Stage.ANCHOR, List.of(new ProviderAnchorsRule(keys, MIN_VOCABULARIES)),
                    Stage.LINK, List.of(new ProductVariantsRule())
                ),
                List.of(entries -> new ProviderState())
            ))
            .register(TermFormat.MODEL_ID, new RulePipeline(
                Map.of(
                    Stage.SORT, List.of(
                        new ExcludedRule(),
                        new MovingAliasesRule(),
                        StructuralRule.tiers(),
                        StructuralRule.offerings(),
                        new NamedReposRule(),
                        new QuantizationNamesRule(),
                        new DeclaredQuantizationsRule(),
                        new ModelsRule()
                    ),
                    Stage.GUARD, List.of(
                        new VetoRule(),
                        new TunedApartRule()
                    ),
                    Stage.GROUP, List.of(
                        new DeclaredIdentityRule(),
                        new SameKeyAndDateRule(),
                        new NormalisedKeyRule(),
                        new AuthorAsideRule(),
                        new SameWordsRule()
                    ),
                    Stage.ANCHOR, List.of(
                        new ModelAnchorsRule(MIN_VOCABULARIES),
                        new KeyClashRule()
                    ),
                    Stage.LINK, List.of(
                        new CopiesInGroupRule(),
                        new DatedOnlyGroupRule(),
                        new SnapshotsRule(MIN_VOCABULARIES),
                        new UndatedRule(),
                        new CopiesUnderModelRule(MIN_VOCABULARIES),
                        new MovingAliasLinkRule(MIN_VOCABULARIES),
                        new StructuralVariantsRule()
                    ),
                    Stage.CHECK, List.of(
                        new SeveralSameRule(),
                        new SpreadsRule(),
                        new NamesDisagreeRule(),
                        new LargeGroupRule()
                    )
                ),
                List.of(ModelState::standard)
            ));
    }
}
