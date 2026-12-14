package tech.illuin.wombat.security.user;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.persistence.backend.api.repository.Page;
import tech.illuin.wombat.persistence.backend.api.repository.Slice;
import tech.illuin.wombat.security.Caller;
import tech.illuin.wombat.security.Role;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;

import static tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity.now;

@ApplicationScoped
public class UserService
{
    private final UserRepository users;

    public UserService(UserRepository users)
    {
        this.users = users;
    }

    /**
     * Creates or refreshes the caller's row: name, email and roles as of now. {@code caller.roles()} must be the roles
     * mapped from the identity provider and {@code auth.roles.*} only, without the ones granted in Wombat.
     */
    @Transactional
    public UserEntity record(Caller caller)
    {
        UserEntity user = this.findOrNew(caller);
        user.name = caller.name();
        user.email = caller.email();
        user.roles = caller.roles().isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(caller.roles());
        user.lastSeenAt = now();
        if (!this.users.isPersistent(user))
            this.users.persist(user);
        return user;
    }

    /**
     * The caller's row, created if missing but never overwritten: for recording who owns, created or granted something. A
     * new row takes the caller's roles, which can only be mapped ones since nothing can be granted to a user without a row.
     */
    @Transactional
    public UserEntity ensure(Caller caller)
    {
        UserEntity user = this.findOrNew(caller);
        if (!this.users.isPersistent(user))
        {
            user.name = caller.name();
            user.email = caller.email();
            user.roles = caller.roles().isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(caller.roles());
            this.users.persist(user);
        }
        return user;
    }

    private UserEntity findOrNew(Caller caller)
    {
        return this.users.findByIdentity(caller.issuer(), caller.subject()).orElseGet(() -> {
            UserEntity created = new UserEntity();
            created.issuer = caller.issuer();
            created.subject = caller.subject();
            return created;
        });
    }

    /**
     * @param query only the users whose name or email contains it, every one when null
     */
    @Transactional
    public Page<UserEntity> list(String query, Slice slice)
    {
        return this.users.findPage(query, slice);
    }

    @Transactional
    public List<UserEntity> byIds(Collection<String> ids)
    {
        return ids.isEmpty() ? List.of() : this.users.findByIds(ids);
    }
}
