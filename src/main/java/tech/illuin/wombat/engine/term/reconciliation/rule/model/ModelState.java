package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.core.term.VariantRelation;
import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.PipelineState;
import tech.illuin.wombat.engine.term.reconciliation.evidence.TermEvidence;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.tools.Copies;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKeyParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What the model rules share over a run, on top of the {@code RunContext} every pipeline has: how keys read, what tells
 * a copy, what the metadata says, and the terms they set aside along the way.
 */
public final class ModelState implements PipelineState
{
    public final ModelKeyParser keys;
    public final Copies copies;
    public final TermEvidence evidence;

    /** Set aside: moving aliases, linked last */
    public final List<Candidate> movers;
    /** Set aside: tiers, offerings and declared quantizations, by term */
    public final Map<String, Structural> structural;
    /** Repos another term names as a model's weights */
    public final Set<String> named;
    /** Repos declaring a quantization of a base they aren't named after */
    public final Set<String> unlike;
    /** The pairs R1 joined, which snapshots follow */
    public final List<List<String>> declared;
    /** The models of each anchor's group, copies aside */
    public final Map<Anchor, List<Candidate>> modelsOf;
    /** Groups made of copies only, waiting for their model */
    public final List<List<Candidate>> copyGroups;

    private final Map<String, Candidate> byTerm;
    private final Map<String, ModelKey> keyOf;

    public ModelState(ModelKeyParser keys, Copies copies, TermEvidence evidence, List<Candidate> entries)
    {
        this.keys = keys;
        this.copies = copies;
        this.evidence = evidence;
        this.movers = new ArrayList<>();
        this.structural = new LinkedHashMap<>();
        this.named = new HashSet<>();
        this.unlike = new HashSet<>();
        this.declared = new ArrayList<>();
        this.modelsOf = new IdentityHashMap<>();
        this.copyGroups = new ArrayList<>();
        this.byTerm = new HashMap<>();
        this.keyOf = new HashMap<>();
        for (Candidate entry : entries)
        {
            this.byTerm.put(entry.term(), entry);
            this.keyOf.put(entry.term(), keys.parse(entry.key()));
        }
    }

    /**
     * @return the state of a run over {@code entries}, with the default key reading, copies and evidence
     */
    public static ModelState standard(List<Candidate> entries)
    {
        return new ModelState(ModelKeyParser.DEFAULT, Copies.DEFAULT, TermEvidence.DEFAULT, entries);
    }

    /**
     * @return {@code term}'s key as the rules read it
     */
    public ModelKey key(Candidate term)
    {
        return this.keyOf.get(term.term());
    }

    /**
     * @return what copy {@code term} is, empty for a model; a repo named as a model's weights, or one declaring a base it
     *         isn't named after, counts its declaration for nothing
     */
    public Optional<VariantRelation> copy(Candidate term)
    {
        return this.copies.of(term, !this.named.contains(term.term()) && !this.unlike.contains(term.term()));
    }

    /**
     * @return the model a structural variant derives from, followed down a few levels; the term itself for a model; empty
     *         for a term the catalog doesn't list
     */
    public Optional<Candidate> rootOf(String term)
    {
        Candidate current = this.byTerm.get(term);
        for (int depth = 0; current != null && depth < 5; depth++)
        {
            Structural variant = this.structural.get(current.term());
            if (variant == null)
                return Optional.of(current);
            current = this.byTerm.get(variant.base());
        }
        return Optional.ofNullable(current);
    }

    /**
     * A term set aside as a variant of its base-model.
     *
     * @param term     the variant
     * @param relation {@code tier}, {@code offering} or {@code quantized}
     * @param base     its base-model, as written
     */
    public record Structural(Candidate term, VariantRelation relation, String base) {}
}
