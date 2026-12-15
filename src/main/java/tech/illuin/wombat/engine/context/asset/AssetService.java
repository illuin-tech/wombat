package tech.illuin.wombat.engine.context.asset;

import tools.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.core.source.AssetMonitor;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigAction;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.EnvironmentService;
import tech.illuin.wombat.engine.context.environment.UnknownEnvironmentException;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Manages the assets created through the API. Provisioned ones (declared by the monitored-environments file or a
 * worker) are read-only here, see {@link EnvironmentReconciler}; soft-deleted ones are unknown. Every change is
 * historized, like those of the reconciler.
 * <p>
 * Each method acts in one workspace, {@code null} for the default one: an asset belongs to its environment's workspace,
 * and is unknown from any other.
 */
@ApplicationScoped
public class AssetService
{
    private final AssetRepository repository;
    private final EnvironmentRepository environmentRepository;
    private final AssetHistoryRecorder history;
    private final AssetDefinitionReader reader;
    private final AssetMonitor monitor;
    private final AssetEvaluator evaluator;

    private static final Duration REFRESH_DELAY = Duration.ofSeconds(30);

    public AssetService(
        AssetRepository repository,
        EnvironmentRepository environmentRepository,
        AssetHistoryRecorder history,
        AssetDefinitionReader reader,
        AssetMonitor monitor,
        AssetEvaluator evaluator
    ) {
        this.repository = repository;
        this.environmentRepository = environmentRepository;
        this.history = history;
        this.reader = reader;
        this.monitor = monitor;
        this.evaluator = evaluator;
    }

    @Transactional
    public List<AssetEntity> list(String workspaceId, Optional<String> environmentId)
    {
        if (environmentId.isEmpty())
            return this.repository.findVisibleByEnvironments(this.environmentRepository.findVisibleIds(workspaceId));
        this.environment(workspaceId, environmentId.get());
        return this.repository.findVisibleByEnvironment(environmentId.get());
    }

    @Transactional
    public AssetEntity get(String workspaceId, String id)
    {
        return this.repository.findVisibleById(id)
            .filter(asset -> this.isIn(asset, workspaceId))
            .orElseThrow(() -> new UnknownAssetException(id));
    }

    @Transactional
    public AssetEntity getByUuid(String workspaceId, String uuid)
    {
        return this.repository.findVisibleByUuid(uuid)
            .filter(asset -> this.isIn(asset, workspaceId))
            .orElseThrow(() -> new UnknownAssetException(uuid));
    }

    /**
     * Takes over a soft-deleted asset with the same id, which then keeps its uuid and its history. Any environment can
     * hold it, provisioned or not. The {@code properties} are the type-specific ones (e.g. its {@code profile}), in JSON.
     *
     * @param writableWorkspaces whether the caller writes the assets of a workspace, {@code null} for the default one: an
     *                           asset deleted in a workspace they do not write stays theirs
     */
    @Transactional
    public AssetEntity create(
        String workspaceId,
        String id,
        String environmentId,
        String name,
        String type,
        String description,
        boolean disabled,
        ObjectNode properties,
        Predicate<String> writableWorkspaces
    ) {
        this.environment(workspaceId, environmentId);
        Optional<AssetEntity> existing = this.repository.findByIdOptional(id);
        if (existing.isPresent() && (existing.get().deletedAt == null || !writableWorkspaces.test(this.workspaceOf(existing.get()))))
            throw new AssetConflictException("Asset " + id + " already exists");

        Asset asset = this.reader.readValid(AssetIdentity.of(id, environmentId, type), properties);

        AssetEntity entity = existing.orElseGet(AssetEntity::new);
        entity.id = id;
        entity.environmentId = environmentId;
        entity.owner = null;
        entity.provisioned = false;
        entity.deletedAt = null;
        entity.description = description;
        entity.disabledAt = disabled ? EnvironmentEntity.now() : null;
        apply(entity, name, asset);
        if (existing.isEmpty())
            this.repository.persist(entity);
        this.history.record(AssetConfigAction.CREATE, entity);
        return entity;
    }

    @Transactional
    public AssetEntity update(String workspaceId, String id, String name, String description, boolean disabled, ObjectNode properties)
    {
        AssetEntity entity = this.editable(workspaceId, id);
        Asset asset = this.reader.readValid(AssetIdentity.of(entity.id, entity.environmentId, entity.type), properties);

        boolean changed = !entity.name.equals(name) || !entity.properties.equals(asset);
        entity.description = description;
        entity.disabledAt = EnvironmentService.disabledAt(entity.disabledAt, disabled);
        if (changed)
        {
            apply(entity, name, asset);
            this.history.record(AssetConfigAction.UPDATE, entity);
            this.refreshLater(asset.identity());
        }
        return entity;
    }

    @Transactional
    public void delete(String workspaceId, String id)
    {
        AssetEntity entity = this.editable(workspaceId, id);
        entity.deletedAt = EnvironmentEntity.now();
        this.history.record(AssetConfigAction.DELETE, entity);
        this.refreshLater(entity.properties.identity());
    }

    /**
     * Has the monitor and evaluator discard the components they built for the asset, after a delay leaving the change
     * time to be committed: discarded any sooner, a component could be built again from the asset as it was before.
     */
    private void refreshLater(AssetIdentity identity)
    {
        CompletableFuture.runAsync(() -> {
            this.monitor.refresh(identity);
            this.evaluator.refresh(identity);
        }, CompletableFuture.delayedExecutor(REFRESH_DELAY.toSeconds(), TimeUnit.SECONDS));
    }

    private AssetEntity editable(String workspaceId, String id)
    {
        AssetEntity entity = this.get(workspaceId, id);
        if (entity.provisioned)
            throw new AssetConflictException("Asset " + id + " is provisioned, and cannot be edited");
        return entity;
    }

    /* That of its environment, deleted or not */
    private String workspaceOf(AssetEntity asset)
    {
        return this.environmentRepository.findByIdOptional(asset.environmentId).map(environment -> environment.workspaceId).orElse(null);
    }

    private EnvironmentEntity environment(String workspaceId, String id)
    {
        return this.environmentRepository.findVisibleById(id)
            .filter(environment -> Objects.equals(environment.workspaceId, workspaceId))
            .orElseThrow(() -> new UnknownEnvironmentException(id));
    }

    private boolean isIn(AssetEntity asset, String workspaceId)
    {
        return this.environmentRepository.findVisibleById(asset.environmentId)
            .filter(environment -> Objects.equals(environment.workspaceId, workspaceId))
            .isPresent();
    }

    private static void apply(AssetEntity entity, String name, Asset properties)
    {
        entity.name = name;
        entity.type = properties.type().name();
        entity.properties = properties;
    }
}
