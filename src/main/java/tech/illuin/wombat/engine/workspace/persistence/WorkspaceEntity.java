package tech.illuin.wombat.engine.workspace.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;

import java.time.Instant;

/** A workspace governing environments and simulations; those without one are in the default workspace, which has no row. */
@Entity
@Table(name = "workspaces")
public class WorkspaceEntity
{
    @Id @Column(nullable = false)
    public String id;

    @Column(nullable = false)
    public String name;

    @Column
    public String description;

    /** An emoji shown beside the name. */
    @Column
    public String icon;

    @Column(name = "created_at", nullable = false, columnDefinition = "INTEGER")
    public Instant createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "INTEGER")
    public Instant updatedAt;

    @PrePersist
    void onPersist()
    {
        this.createdAt = EnvironmentEntity.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void onUpdate()
    {
        this.updatedAt = EnvironmentEntity.now();
    }
}
