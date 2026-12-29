package tech.illuin.wombat.engine.workspace;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.context.environment.UnknownEnvironmentException;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentFilter;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.simulation.UnknownSimulationException;
import tech.illuin.wombat.engine.simulation.persistence.SimulationEntity;
import tech.illuin.wombat.engine.simulation.persistence.SimulationLink;
import tech.illuin.wombat.engine.simulation.persistence.SimulationRepository;
import tech.illuin.wombat.engine.workspace.model.Moved;
import tech.illuin.wombat.engine.workspace.model.WorkspaceInfo;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceEntity;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.security.WorkspaceRole;
import tech.illuin.wombat.security.user.WorkspaceGrantEntity;
import tech.illuin.wombat.security.user.WorkspaceGrantRepository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Manages the workspaces, which govern environments and simulations without changing their ids: those without a
 * workspace are in the default one, which has no row and always exists.
 */
@ApplicationScoped
public class WorkspaceService
{
    private final WorkspaceRepository repository;
    private final EnvironmentRepository environmentRepository;
    private final SimulationRepository simulationRepository;
    private final WorkspaceGrantRepository grants;

    private static final String SAME_WORKSPACE = "A simulation must stay in the same workspace as the environments it copies from.";

    private static final Logger logger = LoggerFactory.getLogger(WorkspaceService.class);

    public WorkspaceService(
        WorkspaceRepository repository,
        EnvironmentRepository environmentRepository,
        SimulationRepository simulationRepository,
        WorkspaceGrantRepository grants
    ) {
        this.repository = repository;
        this.environmentRepository = environmentRepository;
        this.simulationRepository = simulationRepository;
        this.grants = grants;
    }

    /**
     * @param only the workspaces to list from, every one when null
     */
    @Transactional
    public Page<WorkspaceInfo> list(Collection<String> only, String query, Slice slice)
    {
        Page<WorkspaceEntity> page = this.repository.findPage(only, query, slice);
        Set<String> ids = page.rows().stream().map(workspace -> workspace.id).collect(Collectors.toSet());
        Map<String, Long> environments = this.environmentRepository.countVisibleByWorkspace(ids);
        Map<String, Long> simulations = this.simulationRepository.countByWorkspace(ids);
        return page.map(workspace -> WorkspaceInfo.from(
            workspace, environments.getOrDefault(workspace.id, 0L), simulations.getOrDefault(workspace.id, 0L)
        ));
    }

    @Transactional
    public WorkspaceInfo get(String id)
    {
        return this.info(this.find(id));
    }

    /**
     * Creates a workspace named after its id unless it exists: a declaration may name one that was never created.
     *
     * @param id {@code null} for the default workspace, which always exists
     */
    @Transactional
    public void ensure(String id)
    {
        if (id == null || this.repository.findByIdOptional(id).isPresent())
            return;
        WorkspaceEntity entity = new WorkspaceEntity();
        entity.id = id;
        entity.name = id;
        this.repository.persist(entity);
        logger.info("Created workspace {}, named by a declaration", id);
    }

    /**
     * Fills in what a declaration tells of a workspace it created: its name, while it is still named after its id, and
     * its description, while it has none. What was set otherwise, e.g. by an admin, is left as is.
     *
     * @return whether it changed, {@code false} for an unknown workspace
     */
    @Transactional
    public boolean adopt(String id, String name, String description)
    {
        Optional<WorkspaceEntity> existing = this.repository.findByIdOptional(id);
        if (existing.isEmpty())
            return false;
        WorkspaceEntity entity = existing.get();
        boolean changed = false;
        if (entity.name.equals(entity.id) && name != null && !name.isBlank() && !name.equals(entity.name))
        {
            entity.name = name;
            changed = true;
        }
        if ((entity.description == null || entity.description.isBlank()) && description != null && !description.isBlank())
        {
            entity.description = description;
            changed = true;
        }
        if (changed)
            logger.info("Named workspace {} {}, as declared", id, entity.name);
        return changed;
    }

    /**
     * @param id {@code null} for the default workspace, which always exists
     * @throws UnknownWorkspaceException when it does not exist
     */
    @Transactional
    public void require(String id)
    {
        if (id != null)
            this.find(id);
    }

    @Transactional
    public WorkspaceInfo create(String id, String name, String description, String icon)
    {
        if (this.repository.findByIdOptional(id).isPresent())
            throw new WorkspaceConflictException("Workspace " + id + " already exists");

        WorkspaceEntity entity = new WorkspaceEntity();
        entity.id = id;
        entity.name = name;
        entity.description = description;
        entity.icon = icon;
        this.repository.persist(entity);
        return WorkspaceInfo.from(entity, 0, 0);
    }

    @Transactional
    public WorkspaceInfo update(String id, String name, String description, String icon)
    {
        WorkspaceEntity entity = this.find(id);
        entity.name = name;
        entity.description = description;
        entity.icon = icon;
        return this.info(entity);
    }

    /**
     * Deletes an empty workspace, so that nothing lands unasked in the default workspace, open to every role on the
     * instance. Its grants go with it, and its soft-deleted environments go back to the default workspace.
     */
    @Transactional
    public void delete(String id)
    {
        WorkspaceEntity entity = this.find(id);
        WorkspaceInfo workspace = this.info(entity);
        if (workspace.environmentCount() > 0 || workspace.simulationCount() > 0)
            throw new WorkspaceConflictException("Workspace " + id + " still holds environments or simulations");
        this.environmentRepository.releaseDeleted(id);
        this.grants.deleteByWorkspace(id);
        this.repository.delete(entity);
    }

    /**
     * Moves every environment and simulation of a workspace to another, all or none. The emptied workspace stays, with
     * its members.
     *
     * @param to {@code null} for the default workspace
     * @throws UnknownWorkspaceException   when either workspace does not exist
     * @throws WorkspaceConflictException naming its provisioned environments, whose declaration sets their workspace
     */
    @Transactional
    public Moved move(String id, String to)
    {
        this.find(id);
        List<String> environments = this.environmentRepository.findVisible(id, new EnvironmentFilter(null, Set.of()), Slice.ALL).rows().stream()
            .map(environment -> environment.id)
            .toList();
        List<String> simulations = this.simulationRepository.findPage(id, null, Slice.ALL).rows().stream()
            .map(simulation -> simulation.id)
            .toList();
        return this.move(id, environments, simulations, to);
    }

    /**
     * Moves environments, with their assets, and simulations from a workspace to another, all or none. A simulation stays
     * in the workspace of the environments it copies from: a move that would split them is refused, offering to move
     * them together when that alone goes through.
     *
     * @param from {@code null} for the default workspace
     * @param to   {@code null} for the default workspace
     * @throws UnknownWorkspaceException   when either workspace does not exist
     * @throws UnknownEnvironmentException naming the environments missing from {@code from}
     * @throws UnknownSimulationException  naming the simulations missing from {@code from}
     * @throws WorkspaceConflictException naming the provisioned environments, or the links the move would split
     */
    @Transactional
    public Moved move(String from, Collection<String> environmentIds, Collection<String> simulationIds, String to)
    {
        this.require(from);
        this.require(to);
        List<EnvironmentEntity> environments = this.environments(from, environmentIds);
        List<SimulationEntity> simulations = this.simulations(from, simulationIds);
        List<String> provisioned = provisioned(environments);
        if (!provisioned.isEmpty())
            throw new WorkspaceConflictException(provisioned.size() == 1
                ? "Can't move " + provisioned.getFirst() + ": it is provisioned, so only its declaration can change its workspace."
                : "Can't move " + and(provisioned) + ": they are provisioned, so only their declaration can change their workspace."
            );

        Moved moving = new Moved(environments.stream().map(environment -> environment.id).toList(), simulations.stream().map(simulation -> simulation.id).toList());
        List<SimulationLink> split = this.split(moving, to);
        if (!split.isEmpty())
            throw this.refusal(from, moving, split, to);

        environments.forEach(environment -> environment.workspaceId = to);
        simulations.forEach(simulation -> simulation.workspaceId = to);
        logger.info("Moved environments {} and simulations {} from {} to {}", moving.environments(), moving.simulations(), describe(from), describe(to));
        return moving;
    }

    /**
     * @throws WorkspaceConflictException when the environment a simulation copies from is in another workspace
     */
    public static void requireSameWorkspace(String simulationWorkspaceId, EnvironmentEntity source)
    {
        if (!Objects.equals(simulationWorkspaceId, source.workspaceId))
            throw new WorkspaceConflictException(
                "Can't copy from " + source.id + ": it is in another workspace. A simulation can only copy from the environments of its own workspace."
            );
    }

    /**
     * Unlinks the simulations of other workspaces from an environment its declaration moved: they keep their copies,
     * which no longer follow it.
     */
    @Transactional
    public void unlink(String environmentId)
    {
        List<String> simulations = this.simulationRepository.links(Set.of(), Set.of(environmentId)).stream()
            .filter(link -> !Objects.equals(link.simulationWorkspaceId(), link.environmentWorkspaceId()))
            .map(SimulationLink::simulationId)
            .distinct()
            .toList();
        if (simulations.isEmpty())
            return;
        this.simulationRepository.unlink(simulations, environmentId);
        logger.warn("Environment {} was moved by its declaration: simulations {}, left in another workspace, no longer copy from it", environmentId, simulations);
    }

    private List<SimulationLink> split(Moved moving, String to)
    {
        return this.simulationRepository.links(moving.simulations(), moving.environments()).stream()
            .filter(link -> link.crossesAfter(moving.simulations(), moving.environments(), to))
            .sorted(Comparator.comparing(SimulationLink::simulationId).thenComparing(SimulationLink::environmentId))
            .toList();
    }

    /* Offers what was asked plus what it links to directly, when moving that alone keeps every link whole */
    private WorkspaceConflictException refusal(String from, Moved moving, List<SimulationLink> split, String to)
    {
        Set<String> environmentIds = new LinkedHashSet<>(moving.environments());
        Set<String> simulationIds = new LinkedHashSet<>(moving.simulations());
        split.forEach(link -> {
            environmentIds.add(link.environmentId());
            simulationIds.add(link.simulationId());
        });
        Moved joint = new Moved(List.copyOf(environmentIds), List.copyOf(simulationIds));

        /* Only what sits here can come along, and a provisioned environment cannot */
        boolean outside = split.stream().anyMatch(link -> !Objects.equals(link.simulationWorkspaceId(), from) || !Objects.equals(link.environmentWorkspaceId(), from));
        boolean provisioned = !outside && !provisioned(this.environments(from, joint.environments())).isEmpty();
        List<SimulationLink> still = outside || provisioned ? List.of() : this.split(joint, to);
        if (!outside && !provisioned && still.isEmpty())
            return new WorkspaceConflictException("Can't move this alone. " + copies(split, "") + " " + SAME_WORKSPACE + " Move them together instead.", joint);
        String either = still.isEmpty() ? "" : " Moving them together won't work either: " + copies(still, " also");
        return new WorkspaceConflictException(
            "Can't move this. " + copies(split, "") + either + " " + SAME_WORKSPACE + " Remove those copies first, or move the whole workspace.", null
        );
    }

    private List<EnvironmentEntity> environments(String workspaceId, Collection<String> ids)
    {
        List<EnvironmentEntity> environments = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String id : new LinkedHashSet<>(ids))
            this.environmentRepository.findVisibleById(id)
                .filter(environment -> Objects.equals(environment.workspaceId, workspaceId))
                .ifPresentOrElse(environments::add, () -> missing.add(id));
        if (!missing.isEmpty())
            throw new UnknownEnvironmentException(String.join(", ", missing));
        return environments;
    }

    private List<SimulationEntity> simulations(String workspaceId, Collection<String> ids)
    {
        List<SimulationEntity> simulations = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String id : new LinkedHashSet<>(ids))
            this.simulationRepository.findByIdOptional(id)
                .filter(simulation -> Objects.equals(simulation.workspaceId, workspaceId))
                .ifPresentOrElse(simulations::add, () -> missing.add(id));
        if (!missing.isEmpty())
            throw new UnknownSimulationException(String.join(", ", missing));
        return simulations;
    }

    private static List<String> provisioned(List<EnvironmentEntity> environments)
    {
        return environments.stream().filter(environment -> environment.provisioned).map(environment -> environment.id).toList();
    }

    /* A sentence per simulation, e.g. "what-if copies from prod and staging." */
    private static String copies(List<SimulationLink> links, String also)
    {
        Map<String, List<String>> bySimulation = links.stream()
            .collect(Collectors.groupingBy(SimulationLink::simulationId, LinkedHashMap::new, Collectors.mapping(SimulationLink::environmentId, Collectors.toList())));
        return bySimulation.entrySet().stream()
            .map(entry -> entry.getKey() + also + " copies from " + and(entry.getValue()) + ".")
            .collect(Collectors.joining(" "));
    }

    private static String and(List<String> ids)
    {
        if (ids.size() == 1)
            return ids.getFirst();
        return String.join(", ", ids.subList(0, ids.size() - 1)) + " and " + ids.getLast();
    }

    /**
     * Moves everything a workspace holds to another, carries its members over, then deletes it, all or none. A member of
     * both keeps the higher role. Merged into the default workspace, which has no members, its members lose their role.
     *
     * @param to {@code null} for the default workspace
     * @throws UnknownWorkspaceException   when either workspace does not exist
     * @throws WorkspaceConflictException naming its provisioned environments, whose declaration sets their workspace
     */
    @Transactional
    public Moved merge(String id, String to)
    {
        Moved moved = this.move(id, to);
        if (to != null)
            for (WorkspaceGrantEntity grant : this.grants.findByWorkspace(id))
                this.carry(grant, to);
        this.delete(id);
        logger.info("Merged {} into {}", describe(id), describe(to));
        return moved;
    }

    /**
     * @param id {@code null} for the default workspace
     */
    public static String describe(String id)
    {
        return id == null ? "the default workspace" : "workspace " + id;
    }

    /* Kept as it was granted: the member's role, by whom, and when */
    private void carry(WorkspaceGrantEntity grant, String to)
    {
        Optional<WorkspaceGrantEntity> held = this.grants.findByWorkspaceAndUser(to, grant.userId);
        if (held.isEmpty())
        {
            grant.workspaceId = to;
            return;
        }
        if (rank(grant.role) > rank(held.get().role))
        {
            held.get().role = grant.role;
            held.get().grantedBy = grant.grantedBy;
            held.get().grantedAt = grant.grantedAt;
        }
        this.grants.delete(grant);
    }

    private static int rank(String role)
    {
        return WorkspaceRole.fromValue(role).map(Enum::ordinal).orElse(-1);
    }

    private WorkspaceEntity find(String id)
    {
        return this.repository.findByIdOptional(id).orElseThrow(() -> new UnknownWorkspaceException(id));
    }

    private WorkspaceInfo info(WorkspaceEntity entity)
    {
        Set<String> ids = Set.of(entity.id);
        return WorkspaceInfo.from(
            entity,
            this.environmentRepository.countVisibleByWorkspace(ids).getOrDefault(entity.id, 0L),
            this.simulationRepository.countByWorkspace(ids).getOrDefault(entity.id, 0L)
        );
    }
}
