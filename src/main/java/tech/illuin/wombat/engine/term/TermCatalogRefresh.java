package tech.illuin.wombat.engine.term;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.engine.term.reconciliation.TermReconciliation;

/**
 * Lists the modules' terms from startup on, then periodically, off the request threads: some come from a module's
 * system, e.g. the models the Ecologits API knows. Each refresh is followed by a reconciliation of the terms (D13).
 */
@ApplicationScoped
public class TermCatalogRefresh
{
    private final TermCatalog catalog;
    private final TermReconciliation reconciliation;

    public TermCatalogRefresh(TermCatalog catalog, TermReconciliation reconciliation)
    {
        this.catalog = catalog;
        this.reconciliation = reconciliation;
    }

    @Scheduled(
        identity = "wombat-term-catalog-refresh",
        every = "${wombat.module.referential.refresh-every:24h}",
        delayed = "${wombat.module.referential.refresh-delay:15s}",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP
    )
    void refresh()
    {
        this.catalog.refresh();
        this.reconciliation.run();
    }
}
