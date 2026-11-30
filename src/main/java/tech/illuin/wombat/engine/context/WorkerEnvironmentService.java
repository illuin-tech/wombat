package tech.illuin.wombat.engine.context;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.monitor.MonitoredEnvironments;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The environments a worker declares to its aggregator: those of its database, i.e. its monitored-environments file
 * and, with {@code wombat.worker.environments.api}, those created through {@code api/environments} and
 * {@code api/assets}, e.g. by a sidecar listing the namespaces of its cluster.
 * <p>
 * Nothing is declared before the file is reconciled into the database at startup. The database is in memory, so after
 * a restart it only holds the file's environments: until something is created through the API again, the worker
 * declares nothing either, so that the aggregator keeps the assets it was declared before.
 */
@ApplicationScoped
public class WorkerEnvironmentService
{
    private static final Logger logger = LoggerFactory.getLogger(WorkerEnvironmentService.class);

    private final boolean api;
    private final EnvironmentRepository repository;
    private final AssetRepository assetRepository;

    private volatile boolean reconciled;

    public WorkerEnvironmentService(
        WombatProperties wombat,
        EnvironmentRepository repository,
        AssetRepository assetRepository
    ) {
        this.api = wombat.mode() == NodeMode.worker && wombat.worker().environments().api();
        this.repository = repository;
        this.assetRepository = assetRepository;
    }

    /**
     * What the worker declares to its aggregator: its environments and assets, disabled ones included. Empty until the
     * file is reconciled at startup, and while its environments are also managed through the API and nothing was
     * created there since it started.
     */
    @Transactional
    public Optional<MonitoredEnvironments> current()
    {
        if (!this.reconciled || this.api && !this.createdThroughApi())
            return Optional.empty();

        Map<String, Environment> environments = new LinkedHashMap<>();
        for (EnvironmentEntity entity : this.repository.findVisible())
        {
            List<Asset> assets = this.assetRepository.findVisibleByEnvironment(entity.id).stream()
                .map(AssetEntity::toProperties)
                .filter(asset -> !(asset instanceof UnrecognizedAsset))
                .toList();
            environments.put(entity.id, new Environment(entity.id, assets));
        }
        return Optional.of(new MonitoredEnvironments(environments));
    }

    /* The persistence engine runs a first declaration before the reconciliation, when the database is not filled yet */
    void onStart(@Observes @Priority(EnvironmentReconciler.STARTUP_PRIORITY_RECONCILE + 1) StartupEvent event)
    {
        this.reconciled = true;
        if (this.api)
            logger.info("Worker environments are also managed through api/environments and api/assets: nothing is declared to the aggregator until something is created there");
    }

    /** Deleted ones included: the database is in memory, so whatever it holds was created since the worker started. */
    private boolean createdThroughApi()
    {
        return this.repository.listAll().stream().anyMatch(entity -> !entity.provisioned)
            || this.assetRepository.listAll().stream().anyMatch(entity -> !entity.provisioned);
    }
}
