package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.PipelineState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What the provider rules share over a run, on top of the {@code RunContext} every pipeline has.
 */
public final class ProviderState implements PipelineState
{
    /** Hosting products of another provider, with its key */
    public final List<Map.Entry<Candidate, String>> products = new ArrayList<>();
}
