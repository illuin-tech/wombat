package tech.illuin.wombat.persistence.backend.push;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.monitor.WorkerDeclaration;
import tech.illuin.wombat.persistence.backend.api.Action;

import java.util.function.Supplier;

public class EnvironmentDeclaration implements Action
{
    private final WombatEnvironmentClient client;
    private final String worker;
    private final Supplier<WorkerDeclaration> declaration;

    private static final Logger logger = LoggerFactory.getLogger(EnvironmentDeclaration.class);

    /** @param declaration read at every run, as the action itself is only created once */
    public EnvironmentDeclaration(WombatEnvironmentClient client, String worker, Supplier<WorkerDeclaration> declaration)
    {
        this.client = client;
        this.worker = worker;
        this.declaration = declaration;
    }

    @Override
    public void run()
    {
        WorkerDeclaration current = this.declaration.get();
        try {
            this.client.declare(this.worker, current);
            logger.debug(
                "Declared environments {} and {} inferred profile(s) to the aggregator as worker {}",
                current.environments().keySet(), current.profiles().size(), this.worker
            );
        }
        catch (FeignException e) {
            logger.warn("Failed to declare environments to the aggregator as worker {}, retrying with the next run: {}", this.worker, e.getMessage());
        }
    }
}
