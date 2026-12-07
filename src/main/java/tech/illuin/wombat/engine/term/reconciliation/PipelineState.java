package tech.illuin.wombat.engine.term.reconciliation;

import java.util.List;

/**
 * What the rules of one pipeline share over a run, beyond what every format's rules do through {@link RunContext}, e.g.
 * how model keys read; a rule reads it with {@link RunContext#state(Class)}.
 */
public interface PipelineState
{
    /**
     * Makes a pipeline's state at the start of each run.
     */
    @FunctionalInterface
    interface Factory
    {
        /**
         * @param entries the run's terms
         */
        PipelineState create(List<Candidate> entries);
    }
}
