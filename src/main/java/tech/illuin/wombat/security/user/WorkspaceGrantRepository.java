package tech.illuin.wombat.security.user;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class WorkspaceGrantRepository extends Repository<WorkspaceGrantEntity, String>
{
    public WorkspaceGrantRepository()
    {
        super(WorkspaceGrantEntity.class);
    }

    public Optional<WorkspaceGrantEntity> findByWorkspaceAndUser(String workspaceId, String userId)
    {
        return getEntityManager()
            .createQuery("FROM WorkspaceGrantEntity WHERE workspaceId = :workspaceId AND userId = :userId", WorkspaceGrantEntity.class)
            .setParameter("workspaceId", workspaceId)
            .setParameter("userId", userId)
            .getResultStream()
            .findFirst();
    }

    public List<WorkspaceGrantEntity> findByWorkspace(String workspaceId)
    {
        return getEntityManager()
            .createQuery("FROM WorkspaceGrantEntity WHERE workspaceId = :workspaceId", WorkspaceGrantEntity.class)
            .setParameter("workspaceId", workspaceId)
            .getResultList();
    }

    /** The members of a workspace with their users: rows of {@code [grant, user]}, by name. */
    public List<Object[]> findByWorkspaceWithUser(String workspaceId)
    {
        return getEntityManager()
            .createQuery("select g, u from WorkspaceGrantEntity g, UserEntity u where u.id = g.userId and g.workspaceId = :workspaceId order by u.name, u.subject", Object[].class)
            .setParameter("workspaceId", workspaceId)
            .getResultList();
    }

    /** Every grant with its user's identity: rows of {@code [issuer, subject, workspaceId, role]}. */
    public List<Object[]> findAllWithIdentity()
    {
        return getEntityManager()
            .createQuery("select u.issuer, u.subject, g.workspaceId, g.role from WorkspaceGrantEntity g, UserEntity u where u.id = g.userId", Object[].class)
            .getResultList();
    }

    public void deleteByWorkspace(String workspaceId)
    {
        getEntityManager()
            .createQuery("DELETE FROM WorkspaceGrantEntity WHERE workspaceId = :workspaceId")
            .setParameter("workspaceId", workspaceId)
            .executeUpdate();
    }
}
