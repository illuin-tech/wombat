package tech.illuin.wombat.security.apikey;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.persistence.backend.api.repository.Where;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class ApiKeyRepository extends Repository<ApiKeyEntity, String>
{
    public ApiKeyRepository()
    {
        super(ApiKeyEntity.class);
    }

    public Optional<ApiKeyEntity> findByHash(String keyHash)
    {
        List<ApiKeyEntity> results = getEntityManager()
            .createQuery("FROM ApiKeyEntity WHERE keyHash = :keyHash", ApiKeyEntity.class)
            .setParameter("keyHash", keyHash)
            .setMaxResults(1)
            .getResultList();
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    /**
     * @param ownerId  only the keys of this user, every user's when null
     * @param query    only the keys whose name or owner's name contains it, every one when null
     * @param activeAt only the keys neither revoked nor expired at this instant, every one when null
     * @return the keys, newest first
     */
    public Page<ApiKeyEntity> findPage(String ownerId, String query, Instant activeAt, Slice slice)
    {
        Where where = new Where()
            .join("LEFT JOIN UserEntity owner ON owner.id = e.ownerId")
            .and("e.ownerId = :ownerId", "ownerId", ownerId)
            .contains(query, "e.name", "COALESCE(owner.name, owner.subject)")
            .and("e.revokedAt IS NULL AND (e.expiresAt IS NULL OR e.expiresAt > :activeAt)", "activeAt", activeAt);
        return this.findPage(where, "e.createdAt DESC, e.id", slice);
    }
}
