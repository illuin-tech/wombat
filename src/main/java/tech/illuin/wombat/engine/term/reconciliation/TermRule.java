package tech.illuin.wombat.engine.term.reconciliation;

import java.util.Map;

/**
 * One step of a reconciliation: it reads and changes the run's {@link RunContext}, e.g. sets terms aside, joins them into
 * groups, mints anchors or links terms to them, and records what it applied to with {@link RunContext#hit}.
 * <p>
 * A rule's settings are its constructor's parameters, defaulting in its class; {@link ReconciliationPipelines} puts the
 * rules in order, with other settings where a pipeline needs them. To add one, write a class and put it in its place in
 * the list.
 */
public interface TermRule
{
    RuleInfo info();

    /**
     * @return the parameters it was built with, by kebab-case name, as the report shows them; none by default
     */
    default Map<String, Object> settings()
    {
        return Map.of();
    }

    void apply(RunContext context);
}
