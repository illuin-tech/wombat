package tech.illuin.wombat.security.apikey;

import jakarta.enterprise.context.ApplicationScoped;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        List<String> where = new ArrayList<>(List.of("1 = 1"));
        Map<String, Object> parameters = new HashMap<>();
        if (ownerId != null)
        {
            where.add("e.ownerId = :ownerId");
            parameters.put("ownerId", ownerId);
        }
        if (query != null && !query.isBlank())
        {
            where.add("""
                (LOWER(e.name) LIKE :query ESCAPE '!' OR EXISTS (
                    SELECT 1 FROM UserEntity owner
                    WHERE owner.id = e.ownerId AND LOWER(COALESCE(owner.name, owner.subject)) LIKE :query ESCAPE '!'
                ))""");
            parameters.put("query", contains(query));
        }
        if (activeAt != null)
        {
            where.add("e.revokedAt IS NULL AND (e.expiresAt IS NULL OR e.expiresAt > :activeAt)");
            parameters.put("activeAt", activeAt);
        }
        return this.findPage(String.join(" AND ", where), parameters, "e.createdAt DESC, e.id", slice);
    }
}
