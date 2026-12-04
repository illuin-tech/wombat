package tech.illuin.wombat.engine.term;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Lists the modules' terms from startup on, then periodically, off the request threads: some come from a module's
 * system, e.g. the models the Ecologits API knows.
 */
@ApplicationScoped
public class TermCatalogRefresh
{
    private final TermCatalog catalog;

    public TermCatalogRefresh(TermCatalog catalog)
    {
        this.catalog = catalog;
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
    }
}
