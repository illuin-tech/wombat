package tech.illuin.wombat.persistence.backend.push;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.worker.WorkerInfo;
import tech.illuin.wombat.persistence.backend.api.Action;

import java.util.function.Supplier;

/**
 * Tells the aggregator what this worker runs and how it is configured, along its declaration. An aggregator older than
 * this worker does not serve it: the worker samples and pushes all the same.
 */
public class WorkerInfoReport implements Action
{
    private final WombatWorkerClient client;
    private final String worker;
    private final Supplier<WorkerInfo> info;

    private static final Logger logger = LoggerFactory.getLogger(WorkerInfoReport.class);

    public WorkerInfoReport(WombatWorkerClient client, String worker, Supplier<WorkerInfo> info)
    {
        this.client = client;
        this.worker = worker;
        this.info = info;
    }

    @Override
    public void run()
    {
        try {
            this.client.report(this.worker, this.info.get());
            logger.debug("Reported its info to the aggregator as worker {}", this.worker);
        }
        catch (FeignException e) {
            logger.debug("Failed to report its info to the aggregator as worker {}, retrying with the next run: {}", this.worker, e.getMessage());
        }
    }
}
