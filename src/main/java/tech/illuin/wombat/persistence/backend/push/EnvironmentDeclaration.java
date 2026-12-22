package tech.illuin.wombat.persistence.backend.push;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.monitor.WorkerDeclaration;
import tech.illuin.wombat.persistence.backend.api.Action;

public class EnvironmentDeclaration implements Action
{
    private final WombatEnvironmentClient client;
    private final String worker;
    private final WorkerDeclaration declaration;

    private static final Logger logger = LoggerFactory.getLogger(EnvironmentDeclaration.class);

    public EnvironmentDeclaration(WombatEnvironmentClient client, String worker, WorkerDeclaration declaration)
    {
        this.client = client;
        this.worker = worker;
        this.declaration = declaration;
    }

    @Override
    public void run()
    {
        try {
            this.client.declare(this.worker, this.declaration);
            logger.debug(
                "Declared environments {} and {} inferred profile(s) to the aggregator as worker {}",
                this.declaration.environments().keySet(), this.declaration.profiles().size(), this.worker
            );
        }
        catch (FeignException e) {
            logger.warn("Failed to declare environments to the aggregator as worker {}, retrying with the next run: {}", this.worker, e.getMessage());
        }
    }
}
