package tech.illuin.wombat.engine.term.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * The one row replicas claim before a run (D13).
 */
@Entity
@Table(name = "term_reconciliation_lock")
public class TermReconciliationLockEntity
{
    @Id @Column(nullable = false)
    public long id;

    @Column
    public String owner;

    @Column(name = "locked_until", columnDefinition = "INTEGER")
    public Instant lockedUntil;
}
