package tech.illuin.wombat.security.user;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.narayana.jta.QuarkusTransactionException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.workspace.persistence.WorkspaceRepository;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Role;
import tech.illuin.wombat.security.WorkspaceRole;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Roles granted by admins: on the instance from the users page, and on workspaces from their page. Every request needs
 * its caller's grants, so they are all held in memory: reloaded after each change here, and at least every
 * {@link #RELOAD_INTERVAL} so other replicas' changes show up too.
 */
@ApplicationScoped
public class RoleGrantService
{
    static final Duration RELOAD_INTERVAL = Duration.ofMinutes(1);

    private static final Logger logger = LoggerFactory.getLogger(RoleGrantService.class);

    private final RoleGrantRepository grants;
    private final WorkspaceGrantRepository workspaceGrants;
    private final WorkspaceRepository workspaces;
    private final UserRepository users;
    private final UserService userService;

    private volatile Snapshot snapshot;

    public RoleGrantService(
        RoleGrantRepository grants,
        WorkspaceGrantRepository workspaceGrants,
        WorkspaceRepository workspaces,
        UserRepository users,
        UserService userService
    ) {
        this.grants = grants;
        this.workspaceGrants = workspaceGrants;
        this.workspaces = workspaces;
        this.users = users;
        this.userService = userService;
    }

    /** True when {@link #of} would answer from missing or outdated grants: call {@link #reloadIfStale()} first, off the event loop. */
    public boolean isStale()
    {
        Snapshot current = this.snapshot;
        return current == null || current.loadedAt().plus(RELOAD_INTERVAL).isBefore(Instant.now());
    }

    /** Blocking. On failure the previous grants stay in use (none before the first load) until the next interval. */
    public synchronized void reloadIfStale()
    {
        if (!this.isStale())
            return;
        try {
            this.reload();
        }
        catch (QuarkusTransactionException e) {
            logger.warn("Could not load the roles granted in Wombat, using the previous ones", e);
            Snapshot previous = this.snapshot;
            this.snapshot = previous == null ? new Snapshot(Map.of(), Map.of(), Instant.now()) : new Snapshot(previous.byIdentity(), previous.workspacesByIdentity(), Instant.now());
        }
    }

    /** The roles granted to this identity, from memory. */
    public Set<Role> of(String issuer, String subject)
    {
        Snapshot current = this.snapshot;
        if (current == null)
            return Set.of();
        return current.byIdentity().getOrDefault(key(issuer, subject), Set.of());
    }

    /** The workspace roles granted to this identity, by workspace id, from memory. */
    public Map<String, WorkspaceRole> workspacesOf(String issuer, String subject)
    {
        Snapshot current = this.snapshot;
        if (current == null)
            return Map.of();
        return current.workspacesByIdentity().getOrDefault(key(issuer, subject), Map.of());
    }

    /** The roles granted to each user, by user id, for the users page. */
    public Map<String, Map<Role, RoleGrantEntity>> byUser()
    {
        return QuarkusTransaction.requiringNew().call(() -> {
            Map<String, Map<Role, RoleGrantEntity>> byUser = new HashMap<>();
            for (RoleGrantEntity grant : this.grants.listAll())
                Role.fromValue(grant.role).ifPresent(role -> byUser.computeIfAbsent(grant.userId, id -> new HashMap<>()).put(role, grant));
            return byUser;
        });
    }

    public void grant(Caller admin, String userId, String roleValue)
    {
        Role role = role(roleValue);
        QuarkusTransaction.requiringNew().run(() -> {
            UserEntity user = this.users.findByIdOptional(userId).orElseThrow(NotFoundException::new);
            if (this.grants.findByUserAndRole(userId, role.value()).isPresent())
                return;

            RoleGrantEntity grant = new RoleGrantEntity();
            grant.userId = user.id;
            grant.role = role.value();
            grant.grantedBy = this.userService.ensure(admin).id;
            this.grants.persist(grant);
            logger.info("{} granted role {} to {}", admin.name(), role.value(), user.name);
        });
        this.reload();
    }

    public void revoke(Caller admin, String userId, String roleValue)
    {
        Role role = role(roleValue);
        QuarkusTransaction.requiringNew().run(() -> {
            UserEntity user = this.users.findByIdOptional(userId).orElseThrow(NotFoundException::new);
            if (role == Role.ADMIN && user.issuer.equals(admin.issuer()) && user.subject.equals(admin.subject()))
                throw new ClientErrorException("You cannot remove your own admin role", Response.Status.CONFLICT);

            this.grants.findByUserAndRole(userId, role.value()).ifPresent(grant -> {
                this.grants.delete(grant);
                logger.info("{} removed role {} from {}", admin.name(), role.value(), user.name);
            });
        });
        this.reload();
    }

    /**
     * @throws NotFoundException for an unknown workspace
     */
    public List<WorkspaceMember> members(String workspaceId)
    {
        return QuarkusTransaction.requiringNew().call(() -> {
            this.workspace(workspaceId);
            return this.workspaceGrants.findByWorkspaceWithUser(workspaceId).stream()
                .map(row -> {
                    WorkspaceGrantEntity grant = (WorkspaceGrantEntity) row[0];
                    UserEntity user = (UserEntity) row[1];
                    return new WorkspaceMember(user.id, user.name, user.email, grant.role, grant.grantedAt);
                })
                .toList();
        });
    }

    /**
     * Gives the user this role on the workspace, replacing the one they held there.
     */
    public void grantWorkspace(Caller admin, String workspaceId, String userId, String roleValue)
    {
        WorkspaceRole role = WorkspaceRole.fromValue(roleValue).orElseThrow(() -> new BadRequestException("Unknown workspace role " + roleValue));
        QuarkusTransaction.requiringNew().run(() -> {
            this.workspace(workspaceId);
            UserEntity user = this.users.findByIdOptional(userId).orElseThrow(NotFoundException::new);
            WorkspaceGrantEntity grant = this.workspaceGrants.findByWorkspaceAndUser(workspaceId, userId).orElseGet(WorkspaceGrantEntity::new);
            if (role.value().equals(grant.role))
                return;

            grant.workspaceId = workspaceId;
            grant.userId = user.id;
            grant.role = role.value();
            grant.grantedBy = this.userService.ensure(admin).id;
            grant.grantedAt = EnvironmentEntity.now();
            if (!this.workspaceGrants.isPersistent(grant))
                this.workspaceGrants.persist(grant);
            logger.info("{} made {} a workspace {} of {}", admin.name(), user.name, role.value(), workspaceId);
        });
        this.reload();
    }

    public void revokeWorkspace(Caller admin, String workspaceId, String userId)
    {
        QuarkusTransaction.requiringNew().run(() -> {
            this.workspace(workspaceId);
            UserEntity user = this.users.findByIdOptional(userId).orElseThrow(NotFoundException::new);
            this.workspaceGrants.findByWorkspaceAndUser(workspaceId, userId).ifPresent(grant -> {
                this.workspaceGrants.delete(grant);
                logger.info("{} removed {} from workspace {}", admin.name(), user.name, workspaceId);
            });
        });
        this.reload();
    }

    private void workspace(String workspaceId)
    {
        if (this.workspaces.findByIdOptional(workspaceId).isEmpty())
            throw new NotFoundException("Unknown workspace: " + workspaceId);
    }

    /** Loads every grant again now, e.g. after a merge carried members from a workspace to another. */
    public void reload()
    {
        Map<String, Set<Role>> byIdentity = new HashMap<>();
        List<Object[]> rows = QuarkusTransaction.requiringNew().call(this.grants::findAllWithIdentity);
        for (Object[] row : rows)
            Role.fromValue((String) row[2]).ifPresent(role -> byIdentity.computeIfAbsent(key((String) row[0], (String) row[1]), k -> EnumSet.noneOf(Role.class)).add(role));

        Map<String, Map<String, WorkspaceRole>> workspacesByIdentity = new HashMap<>();
        List<Object[]> workspaceRows = QuarkusTransaction.requiringNew().call(this.workspaceGrants::findAllWithIdentity);
        for (Object[] row : workspaceRows)
            WorkspaceRole.fromValue((String) row[3]).ifPresent(role -> workspacesByIdentity.computeIfAbsent(key((String) row[0], (String) row[1]), k -> new HashMap<>()).put((String) row[2], role));

        this.snapshot = new Snapshot(Map.copyOf(byIdentity), Map.copyOf(workspacesByIdentity), Instant.now());
    }

    private static Role role(String value)
    {
        return Role.fromValue(value).orElseThrow(() -> new BadRequestException("Unknown role " + value));
    }

    private static String key(String issuer, String subject)
    {
        return issuer + '\n' + subject;
    }

    private record Snapshot(Map<String, Set<Role>> byIdentity, Map<String, Map<String, WorkspaceRole>> workspacesByIdentity, Instant loadedAt) {}
}
