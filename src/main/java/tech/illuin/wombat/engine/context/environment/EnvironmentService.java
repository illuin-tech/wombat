package tech.illuin.wombat.engine.context.environment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentFilter;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.workspace.WorkspaceService;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Manages the environments created through the API. Provisioned ones (declared by the monitored-environments file or a
 * worker) are read-only here, see {@link EnvironmentReconciler}; soft-deleted ones are unknown.
 * <p>
 * Each method acts in one workspace, {@code null} for the default one: an environment of another workspace is unknown.
 */
@ApplicationScoped
public class EnvironmentService
{
    private final EnvironmentRepository repository;
    private final AssetRepository assetRepository;
    private final WorkspaceService workspaces;

    private static final Logger logger = LoggerFactory.getLogger(EnvironmentService.class);

    public EnvironmentService(EnvironmentRepository repository, AssetRepository assetRepository, WorkspaceService workspaces)
    {
        this.repository = repository;
        this.assetRepository = assetRepository;
        this.workspaces = workspaces;
    }

    @Transactional
    public Page<EnvironmentEntity> list(String workspaceId, EnvironmentFilter filter, Slice slice)
    {
        return this.repository.findVisible(workspaceId, filter, slice);
    }

    /**
     * @return the ids of the workspace's visible environments
     */
    @Transactional
    public Set<String> ids(String workspaceId)
    {
        return Set.copyOf(this.repository.findVisibleIds(workspaceId));
    }

    /**
     * @return the workspace of each active environment by id, {@code null} for the default workspace
     */
    @Transactional
    public Map<String, String> activeWorkspaces()
    {
        Map<String, String> workspaces = new HashMap<>();
        for (EnvironmentEntity environment : this.repository.findActive())
            workspaces.put(environment.id, environment.workspaceId);
        return workspaces;
    }

    @Transactional
    public EnvironmentEntity get(String workspaceId, String id)
    {
        return this.repository.findVisibleById(id)
            .filter(environment -> Objects.equals(environment.workspaceId, workspaceId))
            .orElseThrow(() -> new UnknownEnvironmentException(id));
    }

    @Transactional
    public EnvironmentEntity getByUuid(String workspaceId, String uuid)
    {
        return this.repository.findVisibleByUuid(uuid)
            .filter(environment -> Objects.equals(environment.workspaceId, workspaceId))
            .orElseThrow(() -> new UnknownEnvironmentException(uuid));
    }

    /**
     * Takes over a soft-deleted environment with the same id, which then keeps its uuid. Ids are unique across
     * workspaces.
     *
     * @throws tech.illuin.wombat.engine.workspace.UnknownWorkspaceException when the workspace does not exist
     */
    @Transactional
    public EnvironmentEntity create(String workspaceId, String id, String name, String description, boolean disabled)
    {
        this.workspaces.require(workspaceId);
        Optional<EnvironmentEntity> existing = this.repository.findByIdOptional(id);
        if (existing.isPresent() && existing.get().deletedAt == null)
            throw new EnvironmentConflictException("Environment " + id + " already exists");

        EnvironmentEntity entity = existing.orElseGet(EnvironmentEntity::new);
        entity.id = id;
        entity.workspaceId = workspaceId;
        entity.name = name;
        entity.description = description;
        entity.provisioned = false;
        entity.deletedAt = null;
        entity.disabledAt = disabled ? EnvironmentEntity.now() : null;
        if (existing.isEmpty())
            this.repository.persist(entity);
        return entity;
    }

    @Transactional
    public EnvironmentEntity update(String workspaceId, String id, String name, String description, boolean disabled)
    {
        EnvironmentEntity entity = this.editable(workspaceId, id);
        entity.name = name;
        entity.description = description;
        entity.disabledAt = disabledAt(entity.disabledAt, disabled);
        return entity;
    }

    /**
     * Soft-deletes an empty environment: its assets have to be deleted first.
     */
    @Transactional
    public void delete(String workspaceId, String id)
    {
        EnvironmentEntity entity = this.editable(workspaceId, id);
        if (this.assetRepository.countVisibleByEnvironment(id) > 0)
            throw new EnvironmentConflictException("Environment " + id + " still holds assets");
        entity.deletedAt = EnvironmentEntity.now();
    }

    private EnvironmentEntity editable(String workspaceId, String id)
    {
        EnvironmentEntity entity = this.get(workspaceId, id);
        if (entity.provisioned)
            throw new EnvironmentConflictException("Environment " + id + " is provisioned, and cannot be edited");
        return entity;
    }

    /**
     * Moves environments, with their assets, from a workspace to another, all or none. Ids are global, so they do not
     * change.
     *
     * @param to {@code null} for the default workspace
     * @return the ids moved
     * @throws tech.illuin.wombat.engine.workspace.UnknownWorkspaceException when {@code to} does not exist
     * @throws UnknownEnvironmentException naming those missing from {@code workspaceId}
     * @throws EnvironmentConflictException naming the provisioned ones, whose declaration sets their workspace
     */
    @Transactional
    public List<String> move(String workspaceId, Collection<String> ids, String to)
    {
        this.workspaces.require(to);
        List<EnvironmentEntity> environments = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String id : new LinkedHashSet<>(ids))
            this.repository.findVisibleById(id)
                .filter(environment -> Objects.equals(environment.workspaceId, workspaceId))
                .ifPresentOrElse(environments::add, () -> missing.add(id));
        if (!missing.isEmpty())
            throw new UnknownEnvironmentException(String.join(", ", missing));
        List<String> provisioned = environments.stream().filter(environment -> environment.provisioned).map(environment -> environment.id).toList();
        if (!provisioned.isEmpty())
            throw new EnvironmentConflictException("Environments " + provisioned + " are provisioned: their declaration sets their workspace");

        environments.forEach(environment -> environment.workspaceId = to);
        List<String> moved = environments.stream().map(environment -> environment.id).toList();
        logger.info("Moved environments {} from {} to {}", moved, WorkspaceService.describe(workspaceId), WorkspaceService.describe(to));
        return moved;
    }

    /** Keeps the time it was disabled at while it stays disabled. */
    public static Instant disabledAt(Instant current, boolean disabled)
    {
        if (!disabled)
            return null;
        return current != null ? current : EnvironmentEntity.now();
    }
}
