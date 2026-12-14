package tech.illuin.wombat.security.user;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class UserRepository extends Repository<UserEntity, String>
{
    public UserRepository()
    {
        super(UserEntity.class);
    }

    public Optional<UserEntity> findByIdentity(String issuer, String subject)
    {
        List<UserEntity> results = getEntityManager()
            .createQuery("FROM UserEntity WHERE issuer = :issuer AND subject = :subject", UserEntity.class)
            .setParameter("issuer", issuer)
            .setParameter("subject", subject)
            .setMaxResults(1)
            .getResultList();
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    /**
     * @param query only the users whose name, or subject without one, or email contains it, every one when null
     * @return the users by name, or subject without one, the oldest first among namesakes
     */
    public Page<UserEntity> findPage(String query, Slice slice)
    {
        Where where = new Where().contains(query, "COALESCE(e.name, e.subject)", "e.email");
        return this.findPage(where, "LOWER(COALESCE(e.name, e.subject)), e.createdAt, e.id", slice);
    }

    public List<UserEntity> findByIds(Collection<String> ids)
    {
        return getEntityManager()
            .createQuery("FROM UserEntity WHERE id IN :ids", UserEntity.class)
            .setParameter("ids", ids)
            .getResultList();
    }
}
