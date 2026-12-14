package tech.illuin.wombat.security.user;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;

import java.util.Collection;
import java.util.List;
import java.util.Map;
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
     * @return the users by name, or subject without one
     */
    public Page<UserEntity> findPage(String query, Slice slice)
    {
        String orderBy = "LOWER(COALESCE(e.name, e.subject)), e.id";
        if (query == null || query.isBlank())
            return this.findPage("1 = 1", Map.of(), orderBy, slice);
        return this.findPage(
            "(LOWER(COALESCE(e.name, e.subject)) LIKE :query ESCAPE '!' OR LOWER(e.email) LIKE :query ESCAPE '!')",
            Map.of("query", contains(query)),
            orderBy,
            slice
        );
    }

    public List<UserEntity> findByIds(Collection<String> ids)
    {
        return getEntityManager()
            .createQuery("FROM UserEntity WHERE id IN :ids", UserEntity.class)
            .setParameter("ids", ids)
            .getResultList();
    }
}
