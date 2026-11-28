package tech.illuin.wombat.persistence.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import tech.illuin.wombat.core.source.data.KubernetesData;

@Entity
@Table(name = "server_metrics")
public class KubernetesMetricEntity extends MetricEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    public Long id;

    @Column(name = "instant_ms", nullable = false, columnDefinition = "INTEGER")
    public long instantMs;

    @Column(name = "window_ms", nullable = false, columnDefinition = "INTEGER")
    public long windowMs;

    @Convert(converter = KubernetesDataConverter.class)
    @Column(nullable = false)
    public KubernetesData data;

    @Column(name = "cpu_nanocores", nullable = false, columnDefinition = "REAL")
    public double cpuNanocores;

    @Column(name = "ram_bytes", nullable = false, columnDefinition = "REAL")
    public double ramBytes;

    /** The total of {@code data}'s power, null when its source measures none: lets queries skip the rows without. */
    @Column(name = "power_watts", columnDefinition = "REAL")
    public Double powerWatts;

    @Convert(converter = BooleanFlagConverter.class)
    @Column(name = "compacted", nullable = false, columnDefinition = "INTEGER")
    public boolean compacted;
}
