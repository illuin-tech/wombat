package tech.illuin.wombat.security.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A role on one workspace, granted to a user by an admin: one per user and workspace. */
@Entity
@Table(name = "workspace_grants")
public class WorkspaceGrantEntity
{
    @Id @Column(nullable = false)
    public String id;

    @Column(name = "workspace_id", nullable = false)
    public String workspaceId;

    @Column(name = "user_id", nullable = false)
    public String userId;

    /** {@link tech.illuin.wombat.security.WorkspaceRole#value()} */
    @Column(nullable = false)
    public String role;

    @Column(name = "granted_by", nullable = false)
    public String grantedBy;

    @Column(name = "granted_at", nullable = false, columnDefinition = "INTEGER")
    public Instant grantedAt;

    @PrePersist
    void onPersist()
    {
        if (this.id == null)
            this.id = UUID.randomUUID().toString();
    }
}
