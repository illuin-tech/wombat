package tech.illuin.wombat.engine.workspace;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.context.environment.model.EnvironmentFilter;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.engine.simulation.persistence.SimulationEntity;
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

import java.util.Collection;
import java.util.List;
import java.util.Map;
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
        this.require(to);
        List<EnvironmentEntity> environments = this.environmentRepository.findVisible(id, new EnvironmentFilter(null, Set.of()), Slice.ALL).rows();
        List<String> provisioned = environments.stream().filter(environment -> environment.provisioned).map(environment -> environment.id).toList();
        if (!provisioned.isEmpty())
            throw new WorkspaceConflictException("Environments " + provisioned + " are provisioned: their declaration sets their workspace");

        List<SimulationEntity> simulations = this.simulationRepository.findPage(id, null, Slice.ALL).rows();
        environments.forEach(environment -> environment.workspaceId = to);
        simulations.forEach(simulation -> simulation.workspaceId = to);
        logger.info("Moved {} environments and {} simulations from {} to {}", environments.size(), simulations.size(), describe(id), describe(to));
        return new Moved(environments.stream().map(environment -> environment.id).toList(), simulations.stream().map(simulation -> simulation.id).toList());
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
