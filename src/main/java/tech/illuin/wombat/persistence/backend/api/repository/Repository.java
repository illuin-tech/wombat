package tech.illuin.wombat.persistence.backend.api.repository;

import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public abstract class Repository<Entity, Id>
{
    @Inject
    protected EntityManager entityManager;

    private final Class<Entity> entityClass;

    protected Repository(Class<Entity> entityClass)
    {
        this.entityClass = entityClass;
    }

    protected EntityManager getEntityManager()
    {
        return this.entityManager;
    }

    public boolean isPersistent(Entity entity)
    {
        return this.entityManager.contains(entity);
    }

    @Transactional
    public void persist(Entity entity)
    {
        this.entityManager.persist(entity);
    }

    @Transactional
    public void persist(Iterable<Entity> entities)
    {
        for (Entity entity : entities)
            this.entityManager.persist(entity);
    }

    @Transactional
    public Entity findById(Id id)
    {
        return this.entityManager.find(this.entityClass, id);
    }

    @Transactional
    public Optional<Entity> findByIdOptional(Id id)
    {
        return Optional.ofNullable(this.findById(id));
    }

    @Transactional
    public List<Entity> listAll()
    {
        return this.entityManager
            .createQuery("FROM " + this.entityClass.getSimpleName(), this.entityClass)
            .getResultList();
    }

    @Transactional
    public void delete(Entity entity)
    {
        Entity managed = this.entityManager.contains(entity) ? entity : this.entityManager.merge(entity);
        this.entityManager.remove(managed);
    }

    @Transactional
    public void deleteById(Id id)
    {
        String idAttribute = this.entityManager.getMetamodel()
            .entity(this.entityClass)
            .getId(Object.class)
            .getName();

        //noinspection SqlSourceToSinkFlow
        this.entityManager
            .createQuery("DELETE FROM " + this.entityClass.getSimpleName() + " WHERE " + idAttribute + " = :id")
            .setParameter("id", id)
            .executeUpdate();
    }

    @Transactional
    public void deleteAll()
    {
        this.entityManager
            .createQuery("DELETE FROM " + this.entityClass.getSimpleName())
            .executeUpdate();
    }

    /**
     * @param where   a JPQL condition on the alias {@code e}, its parameters bound from {@code parameters}
     * @param orderBy a JPQL ordering on the alias {@code e}, total so that slices do not overlap
     * @return the slice of the matching entities, with how many match
     */
    protected Page<Entity> findPage(String where, Map<String, Object> parameters, String orderBy, Slice slice)
    {
        String from = " FROM " + this.entityClass.getSimpleName() + " e WHERE " + where;
        TypedQuery<Long> count = this.entityManager.createQuery("SELECT count(e)" + from, Long.class);
        TypedQuery<Entity> rows = this.entityManager.createQuery("SELECT e" + from + " ORDER BY " + orderBy, this.entityClass);
        parameters.forEach((name, value) -> {
            count.setParameter(name, value);
            rows.setParameter(name, value);
        });
        return new Page<>(slice.apply(rows).getResultList(), count.getSingleResult());
    }

    /**
     * @return the {@code LIKE} pattern matching {@code text} anywhere in a lowercased value, with {@code !} as the
     * escape character
     */
    protected static String contains(String text)
    {
        String escaped = text.trim().toLowerCase()
            .replace("!", "!!")
            .replace("%", "!%")
            .replace("_", "!_");
        return "%" + escaped + "%";
    }
}
