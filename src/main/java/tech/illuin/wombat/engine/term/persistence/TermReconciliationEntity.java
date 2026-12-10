package tech.illuin.wombat.engine.term.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A reconciliation run, with what it changed.
 */
@Entity
@Table(name = "term_reconciliations")
public class TermReconciliationEntity
{
    @Id @Column(name = "started_at", nullable = false, columnDefinition = "INTEGER")
    public Instant startedAt;

    @Column(name = "finished_at", columnDefinition = "INTEGER")
    public Instant finishedAt;

    @Column
    public Long added;

    @Column
    public Long moved;

    @Column
    public Long kept;

    @Column
    public Long retired;

    /** Why it failed, null when it didn't */
    @Column
    public String error;

    /** The figures of each format, as JSON */
    @Column
    public String kpis;
}
