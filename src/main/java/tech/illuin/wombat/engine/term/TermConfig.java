package tech.illuin.wombat.engine.term;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Singleton;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.engine.term.persistence.TermLinkRepository;
import tech.illuin.wombat.engine.term.persistence.TermReconciliationRepository;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.engine.term.reconciliation.TermReconciler;
import tech.illuin.wombat.engine.term.reconciliation.TermReconciliation;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKeyParser;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;
import tech.illuin.wombat.engine.term.report.TermReconciliationReport;

/**
 * Wires the term reconciliation: the rule pipelines, as {@code ReconciliationPipelines} lists them, and the run that
 * writes what they give.
 */
@ApplicationScoped
public class TermConfig
{
    @Singleton
    public TermReconciler provideTermReconciler()
    {
        return TermReconciler.standard();
    }

    @Singleton
    public TermGraph provideTermGraph(TermRepository terms, TermLinkRepository links)
    {
        return new TermGraph(terms, links, ModelKeyParser.DEFAULT, new ProviderKeys(false));
    }

    @Singleton
    public TermReconciliation provideTermReconciliation(
        TermReconciler reconciler,
        TermRepository terms,
        TermLinkRepository links,
        TermReconciliationRepository runs,
        WombatProperties wombat
    ) {
        return new TermReconciliation(reconciler, terms, links, runs, wombat.module().deployment().instanceId());
    }

    @Singleton
    public TermReconciliationReport provideTermReconciliationReport(TermRepository terms, TermLinkRepository links, TermReconciliationRepository runs)
    {
        return new TermReconciliationReport(terms, links, runs);
    }
}
