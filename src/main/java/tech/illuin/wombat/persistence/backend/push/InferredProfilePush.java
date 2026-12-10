package tech.illuin.wombat.persistence.backend.push;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.context.asset.InferredProfileSample;

import java.util.List;

/**
 * Sends a worker's inferred profiles to its aggregator, which records those that changed. The aggregator cannot infer
 * them itself: it does not reach the worker's environments.
 */
public class InferredProfilePush
{
    private final WombatProfileClient client;
    private final String worker;

    private static final Logger logger = LoggerFactory.getLogger(InferredProfilePush.class);

    public InferredProfilePush(WombatProfileClient client, String worker)
    {
        this.client = client;
        this.worker = worker;
    }

    /**
     * Sends every profile the worker infers now: a failure is retried with the next run, which sends them again.
     */
    public void push(List<InferredProfileSample> samples)
    {
        try {
            if (samples.isEmpty())
                return;
            this.client.push(this.worker, samples);
            logger.debug("Sent {} inferred profile(s) to the aggregator as worker {}", samples.size(), this.worker);
        }
        catch (FeignException e) {
            logger.warn("Failed to send the inferred profiles to the aggregator as worker {}, retrying with the next run: {}", this.worker, e.getMessage());
        }
    }
}
