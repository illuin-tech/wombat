package tech.illuin.wombat.engine.simulation;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.InferableProfile;
import tech.illuin.wombat.core.context.VersionHistory;
import tech.illuin.wombat.engine.module.library.SimulatedProfile;
import tech.illuin.wombat.engine.context.SlugHelper;
import tech.illuin.wombat.engine.context.asset.AssetDefinitionReader;
import tech.illuin.wombat.engine.context.asset.InvalidAssetException;
import tech.illuin.wombat.engine.context.asset.UnknownAssetException;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.simulation.model.SimulationAssetInfo;
import tech.illuin.wombat.engine.simulation.model.SourceStatus;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetEntity;
import tech.illuin.wombat.engine.simulation.persistence.SimulationAssetRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationEntity;
import tech.illuin.wombat.engine.simulation.persistence.SimulationRepository;
import tech.illuin.wombat.engine.workspace.WorkspaceService;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Manages the asset definitions of the simulations: copies of real assets, kept as snapshots and synced on demand, or
 * definitions written from scratch. A copy of an asset leaving its profile to infer takes the profile last resolved for
 * it, editable like any declared one: a simulation evaluates what it holds, and never infers. A definition's identity is derived from its row ({@link #asset}), never read from
 * the stored definition.
 */
@ApplicationScoped
public class SimulationAssetService
{
    private final SimulationAssetRepository repository;
    private final SimulationRepository simulationRepository;
    private final AssetRepository assetRepository;
    private final EnvironmentRepository environmentRepository;
    private final AssetDefinitionReader reader;
    private final JsonMapper mapper;
    private final VersionHistory history;

    private static final List<String> IDENTITY_FIELDS = List.of("id", "environmentId", "environment-id", "type");
    /* Internal: a simulation asset belongs to no environment, so this is never served */
    private static final String ENVIRONMENT_PREFIX = "simulation:";

    public SimulationAssetService(
        SimulationAssetRepository repository,
        SimulationRepository simulationRepository,
        AssetRepository assetRepository,
        EnvironmentRepository environmentRepository,
        AssetDefinitionReader reader,
        JsonMapper mapper,
        VersionHistory history
    ) {
        this.repository = repository;
        this.simulationRepository = simulationRepository;
        this.assetRepository = assetRepository;
        this.environmentRepository = environmentRepository;
        this.reader = reader;
        this.mapper = mapper;
        this.history = history;
    }

    /**
     * The identity a simulation asset is evaluated under, apart from any real asset's. Internal: the API never serves
     * its environment.
     */
    public static AssetIdentity identity(String simulationId, String id, String type)
    {
        return AssetIdentity.of(id, ENVIRONMENT_PREFIX + simulationId, type);
    }

    /**
     * The definition under the simulation asset's {@link #identity}: the one it is served and evaluated under.
     */
    public Asset asset(SimulationAssetEntity entity)
    {
        return this.rebind(entity.properties, identity(entity.simulationId, entity.id, entity.type));
    }

    /**
     * The definition under its source's identity, which is how a copy finds the source's activity; under its own
     * without a source.
     */
    public Asset activityAsset(SimulationAssetEntity entity)
    {
        if (entity.sourceAssetId == null)
            return this.asset(entity);
        return this.rebind(entity.properties, AssetIdentity.of(entity.sourceAssetId, entity.sourceEnvironmentId, entity.type));
    }

    @Transactional
    public List<SimulationAssetEntity> list(String workspaceId, String simulationId)
    {
        this.simulation(workspaceId, simulationId);
        return this.repository.findBySimulation(simulationId);
    }

    @Transactional
    public SimulationAssetEntity get(String workspaceId, String simulationId, String id)
    {
        this.simulation(workspaceId, simulationId);
        return this.repository.findOne(simulationId, id).orElseThrow(() -> new UnknownSimulationAssetException(simulationId, id));
    }

    /**
     * Copies {@code sourceAssetId} when given: its type, and its properties unless {@code properties} are given, e.g. a
     * copy edited before it was first saved. Its id, name and description default to the source's, the id made valid
     * and unique within the simulation. Without a source, {@code id}, {@code name}, {@code type} and {@code properties}
     * are required.
     *
     * @throws UnknownSimulationException when the simulation is not in {@code workspaceId}
     * @throws tech.illuin.wombat.engine.workspace.WorkspaceConflictException when the source is in another workspace
     */
    @Transactional
    public SimulationAssetEntity create(
        String workspaceId,
        String simulationId,
        String id,
        String name,
        String description,
        String notes,
        String sourceAssetId,
        String type,
        ObjectNode properties
    ) {
        SimulationEntity simulation = this.simulation(workspaceId, simulationId);
        if (sourceAssetId == null)
        {
            if (id == null || name == null || type == null || properties == null)
                throw new InvalidAssetException("An asset without source requires an id, a name, a type and properties");
            if (this.repository.findOne(simulationId, id).isPresent())
                throw new SimulationAssetConflictException("Asset " + id + " already exists in simulation " + simulationId);
            SimulationAssetEntity entity = this.newEntity(simulation, id, name, description, notes);
            entity.type = type;
            entity.properties = this.readValid(simulationId, id, type, properties);
            this.repository.persist(entity);
            return entity;
        }

        AssetEntity source = this.assetRepository.findVisibleById(sourceAssetId)
            .orElseThrow(() -> new UnknownAssetException(sourceAssetId));
        this.requireInWorkspace(simulation.workspaceId, source);
        if (type != null && !type.equals(source.type))
            throw new InvalidAssetException("Asset " + sourceAssetId + " is of type " + source.type + ", not " + type);
        if (id != null && this.repository.findOne(simulationId, id).isPresent())
            throw new SimulationAssetConflictException("Asset " + id + " already exists in simulation " + simulationId);

        String copyId = id != null ? id : this.uniqueId(simulationId, source.id);
        SimulationAssetEntity entity = properties != null ? this.copy(simulation, source, copyId, properties) : this.copy(simulation, source, copyId);
        if (name != null)
            entity.name = name;
        if (description != null)
            entity.description = description;
        entity.notes = notes;
        this.repository.persist(entity);
        return entity;
    }

    @Transactional
    public SimulationAssetEntity update(String workspaceId, String simulationId, String id, String name, String description, String notes, ObjectNode properties)
    {
        SimulationAssetEntity entity = this.get(workspaceId, simulationId, id);
        entity.name = name;
        entity.description = description;
        entity.notes = notes;
        entity.properties = this.readValid(simulationId, id, entity.type, properties);
        return entity;
    }

    @Transactional
    public void delete(String workspaceId, String simulationId, String id)
    {
        this.repository.delete(this.get(workspaceId, simulationId, id));
    }

    /**
     * Replaces the definition with the source's current one, overwriting any change made to the copy.
     *
     * @throws tech.illuin.wombat.engine.workspace.WorkspaceConflictException when the source is in another workspace
     */
    @Transactional
    public SimulationAssetEntity sync(String workspaceId, String simulationId, String id)
    {
        SimulationAssetEntity entity = this.get(workspaceId, simulationId, id);
        if (entity.sourceAssetId == null)
            throw new SimulationAssetConflictException("Asset " + id + " was not copied from another one");

        AssetEntity source = this.assetRepository.findVisibleById(entity.sourceAssetId)
            .filter(candidate -> this.isSource(entity, candidate))
            .orElseThrow(() -> new SimulationAssetConflictException("The asset " + id + " was copied from was deleted"));
        this.requireInWorkspace(workspaceId, source);
        entity.properties = this.rebind(settled(source.properties, this.history, EnvironmentEntity.now()), identity(simulationId, id, entity.type));
        entity.syncedAt = EnvironmentEntity.now();
        return entity;
    }

    /**
     * Describes the assets, with how each copy stands against its source; the sources are read at once.
     */
    @Transactional
    public List<SimulationAssetInfo> describe(Collection<SimulationAssetEntity> entities)
    {
        Set<String> sourceIds = entities.stream()
            .map(entity -> entity.sourceAssetId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<String, AssetEntity> sources = this.assetRepository.findVisibleByIds(sourceIds).stream()
            .collect(Collectors.toMap(source -> source.id, Function.identity()));

        return entities.stream()
            .map(entity -> SimulationAssetInfo.from(entity, this.asset(entity), this.sourceStatus(entity, sources.get(entity.sourceAssetId))))
            .toList();
    }

    /**
     * A copy of {@code source} into {@code simulation}, not persisted yet, with the profile last resolved for it when it
     * leaves its profile to infer.
     */
    SimulationAssetEntity copy(SimulationEntity simulation, AssetEntity source, String id)
    {
        return this.copy(simulation, source, id, this.definition(settled(source.properties, this.history, EnvironmentEntity.now())));
    }

    /**
     * @return {@code source} with the profile last resolved for it when it leaves its profile to infer; as is otherwise, or
     *         when nothing was resolved for it yet, the copy then failing to evaluate until its profile is edited
     */
    static Asset settled(Asset source, VersionHistory history, Instant now)
    {
        if (!(source.profile() instanceof InferableProfile))
            return source;
        return history.inferred(source, TimeRange.between(now, now)).latest()
            .map(resolved -> Asset.of(source.identity(), source.type(), resolved.profile(), source.settings()))
            .orElse(source);
    }

    /* Validated like any definition written through the API: the source's type may have lost its module since */
    private SimulationAssetEntity copy(SimulationEntity simulation, AssetEntity source, String id, ObjectNode definition)
    {
        SimulationAssetEntity entity = this.newEntity(simulation, id, source.name, source.description, null);
        entity.sourceAssetId = source.id;
        entity.sourceEnvironmentId = source.environmentId;
        entity.type = source.type;
        entity.properties = this.readValid(simulation.id, id, source.type, definition);
        entity.syncedAt = EnvironmentEntity.now();
        return entity;
    }

    /**
     * A copy of {@code original} into {@code simulation} under the same id, keeping its source and when it was synced,
     * not persisted yet.
     */
    SimulationAssetEntity duplicate(SimulationEntity simulation, SimulationAssetEntity original)
    {
        SimulationAssetEntity entity = this.newEntity(simulation, original.id, original.name, original.description, original.notes);
        entity.sourceAssetId = original.sourceAssetId;
        entity.sourceEnvironmentId = original.sourceEnvironmentId;
        entity.type = original.type;
        entity.properties = this.rebind(original.properties, identity(simulation.id, original.id, original.type));
        entity.syncedAt = original.syncedAt;
        return entity;
    }

    /**
     * {@code base} made a valid id, suffixed with {@code -2}, {@code -3}… until no asset of the simulation holds it.
     */
    String uniqueId(String simulationId, String base)
    {
        Set<String> taken = this.repository.findBySimulation(simulationId).stream()
            .map(entity -> entity.id)
            .collect(Collectors.toSet());
        return uniqueId(SlugHelper.slugify(base), taken);
    }

    static String uniqueId(String slug, Set<String> taken)
    {
        String candidate = slug;
        for (int n = 2; taken.contains(candidate); n++)
        {
            String suffix = "-" + n;
            candidate = slug.substring(0, Math.min(slug.length(), SlugHelper.MAX_LENGTH - suffix.length())) + suffix;
        }
        return candidate;
    }

    /* Through its environment */
    private void requireInWorkspace(String simulationWorkspaceId, AssetEntity source)
    {
        this.environmentRepository.findVisibleById(source.environmentId)
            .ifPresent(environment -> WorkspaceService.requireSameWorkspace(simulationWorkspaceId, environment));
    }

    /* A simulation of another workspace is unknown */
    private SimulationEntity simulation(String workspaceId, String simulationId)
    {
        return this.simulationRepository.findByIdOptional(simulationId)
            .filter(simulation -> Objects.equals(simulation.workspaceId, workspaceId))
            .orElseThrow(() -> new UnknownSimulationException(simulationId));
    }

    private SimulationAssetEntity newEntity(SimulationEntity simulation, String id, String name, String description, String notes)
    {
        SimulationAssetEntity entity = new SimulationAssetEntity();
        entity.simulationId = simulation.id;
        entity.id = id;
        entity.name = name;
        entity.description = description;
        entity.notes = notes;
        return entity;
    }

    private Asset readValid(String simulationId, String id, String type, ObjectNode properties)
    {
        Asset asset = this.reader.readValid(identity(simulationId, id, type), properties);
        if (asset.profile() instanceof SimulatedProfile)
            throw new InvalidAssetException("Asset type " + type + " only serves stateless simulations, and cannot be held by one");
        return asset;
    }

    private Asset rebind(Asset asset, AssetIdentity identity)
    {
        return this.reader.read(identity, this.definition(asset));
    }

    /* A source deleted then taken over in another environment is another asset */
    private boolean isSource(SimulationAssetEntity entity, AssetEntity candidate)
    {
        return candidate.environmentId.equals(entity.sourceEnvironmentId);
    }

    /**
     * In sync when a sync would change nothing: the copy is compared with its source as a sync copies it now, with the
     * profile last resolved for it when it leaves its profile to infer.
     */
    private SourceStatus sourceStatus(SimulationAssetEntity entity, AssetEntity source)
    {
        if (entity.sourceAssetId == null)
            return null;
        if (source == null || !this.isSource(entity, source))
            return SourceStatus.SOURCE_REMOVED;
        return this.definition(entity.properties).equals(this.definition(settled(source.properties, this.history, EnvironmentEntity.now())))
            ? SourceStatus.IN_SYNC
            : SourceStatus.DIVERGED;
    }

    /* The definition without its identity, so that a copy and its source compare equal */
    private ObjectNode definition(Asset asset)
    {
        try {
            ObjectNode node = this.mapper.valueToTree(asset);
            node.remove(IDENTITY_FIELDS);
            return node;
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to read the stored definition of asset " + asset.identity().id(), e);
        }
    }
}
