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
    public Long dropped;

    @Column
    public Long retired;

    /** Why it failed, null when it didn't */
    @Column
    public String error;

    /** Each rule with what it applied to, by format, as JSON: the latest run's only */
    @Column
    public String rules;

    /** What the rules flagged, by format, as JSON: the latest run's only */
    @Column
    public String flags;

    /** The terms left unlinked, by format and reason, as JSON: the latest run's only */
    @Column
    public String unlinked;

    /** The figures of each format, as JSON */
    @Column
    public String kpis;
}
