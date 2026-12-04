package tech.illuin.wombat.engine.impact.kubernetes;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.compaction.BucketCompactor;
import tech.illuin.wombat.core.activity.commons.PowerDraw;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.ContainerLocation;
import tech.illuin.wombat.core.evaluation.impact.kubernetes.KubernetesMetricResolver;
import tech.illuin.wombat.engine.impact.commons.MetricBuckets;
import tech.illuin.wombat.core.source.data.KubernetesData;
import tech.illuin.wombat.persistence.dialect.JsonPathDialect;
import tech.illuin.wombat.persistence.model.KubernetesMetricEntity;

import java.util.*;
import java.util.function.ToDoubleFunction;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;

@ApplicationScoped
public class KubernetesMetricRepository extends Repository<KubernetesMetricEntity, Long> implements KubernetesMetricResolver, BucketCompactor
{
    private static final String DATA = "data";
    private static final String SERVICE_ID = "serviceId";
    private static final String SPEND = "spend";

    private final JsonPathDialect dialect;

    public KubernetesMetricRepository()
    {
        this(null);
    }

    @Inject
    public KubernetesMetricRepository(JsonPathDialect dialect)
    {
        super(KubernetesMetricEntity.class);
        this.dialect = dialect;
    }

    @Transactional
    public void save(KubernetesMetricEntity entity)
    {
        persist(entity);
    }

    @Transactional
    public void save(Collection<KubernetesMetricEntity> entities)
    {
        persist(entities);
    }

    @Transactional
    public void deleteByAssetId(String assetId)
    {
        this.getEntityManager()
            .createNativeQuery("DELETE FROM server_metrics WHERE asset_id = ?1")
            .setParameter(1, assetId)
            .executeUpdate();
    }

    @Transactional
    public void deleteByAssetIds(List<String> assetIds)
    {
        if (assetIds.isEmpty())
            return;
        this.getEntityManager()
            .createQuery("DELETE FROM KubernetesMetricEntity WHERE assetId IN :ids")
            .setParameter("ids", assetIds)
            .executeUpdate();
    }

    @Transactional
    public List<KubernetesMetricEntity> listByAssetId(String assetId)
    {
        return getEntityManager()
            .createQuery("FROM KubernetesMetricEntity WHERE assetId = :assetId", KubernetesMetricEntity.class)
            .setParameter("assetId", assetId)
            .getResultList();
    }

    @Transactional
    public long countByAssetId(String assetId)
    {
        return ((Number) getEntityManager()
            .createQuery("SELECT COUNT(m) FROM KubernetesMetricEntity m WHERE m.assetId = :assetId")
            .setParameter("assetId", assetId)
            .getSingleResult()
        ).longValue();
    }

    @Transactional
    public List<KubernetesMetricEntity> findByRange(long startMs, long endMs)
    {
        return getEntityManager()
            .createQuery("FROM KubernetesMetricEntity WHERE instantMs >= :start AND instantMs <= :end", KubernetesMetricEntity.class)
            .setParameter("start", startMs)
            .setParameter("end", endMs)
            .getResultList();
    }

    @Transactional
    public List<KubernetesMetricEntity> findByRangeAndAssets(long startMs, long endMs, List<String> assetIds)
    {
        if (assetIds.isEmpty()) return findByRange(startMs, endMs);
        StringBuilder sql = new StringBuilder(
            "SELECT * FROM server_metrics WHERE instant_ms >= :start AND instant_ms <= :end");
        appendAssetFilter(sql, assetIds);

        Query query = bind(getEntityManager().createNativeQuery(sql.toString(), KubernetesMetricEntity.class), startMs, endMs, assetIds);
        @SuppressWarnings("unchecked")
        List<KubernetesMetricEntity> rows = query.getResultList();
        return rows;
    }

    @Override @Transactional
    public Map<Long, Double> averageCpuPerBucket(TimeRange range, List<String> assetIds)
    {
        List<TimeRange> slots = range.split();
        long startMs = toEpochMs(range.start());
        long endMs = toEpochMs(slots.getLast().end());
        long stepMs = range.resolution().toMillis();
        String bucket = MetricBuckets.expression(startMs, stepMs);
        StringBuilder sql = new StringBuilder(
            "SELECT " + bucket + " AS bucket, SUM(cpuPerInstant * spanMs) / NULLIF(SUM(spanMs), 0) AS cpu FROM ("
            + " SELECT instant_ms, SUM(cpu_nanocores) AS cpuPerInstant, MAX(window_ms) AS spanMs FROM server_metrics"
            + " WHERE compacted = 1 AND instant_ms >= :start AND instant_ms < :end");
        appendAssetFilter(sql, assetIds);
        sql.append(" GROUP BY instant_ms) AS per_instant");
        sql.append(" GROUP BY ").append(bucket).append(" ORDER BY ").append(bucket);

        Query query = bind(getEntityManager().createNativeQuery(sql.toString()), startMs, endMs, assetIds);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();

        Map<Long, Double> perBucket = new LinkedHashMap<>();
        for (Object[] row : rows)
        {
            if (row[1] == null) continue;
            perBucket.put(((Number) row[0]).longValue(), ((Number) row[1]).doubleValue());
        }
        return perBucket;
    }

    @Override @Transactional
    public Map<Long, Map<String, Double>> containerSharesPerBucket(TimeRange range, List<String> assetIds)
    {
        List<TimeRange> slots = range.split();
        long startMs = toEpochMs(range.start());
        long endMs = toEpochMs(slots.getLast().end());
        long stepMs = range.resolution().toMillis();
        StringBuilder sql = new StringBuilder(
            "SELECT bucket, container,"
            + " SUM(cpuTime) * 1.0 / NULLIF(SUM(SUM(cpuTime)) OVER (PARTITION BY bucket), 0) AS share FROM ("
            + " SELECT " + MetricBuckets.expression(startMs, stepMs) + " AS bucket, " + this.dialect.text(DATA, SERVICE_ID) + " AS container,"
            + " cpu_nanocores * window_ms AS cpuTime FROM server_metrics"
            + " WHERE compacted = 1 AND instant_ms >= :start AND instant_ms < :end");
        appendAssetFilter(sql, assetIds);
        sql.append(") AS per_row GROUP BY bucket, container ORDER BY bucket, container");

        Query query = bind(getEntityManager().createNativeQuery(sql.toString()), startMs, endMs, assetIds);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();

        Map<Long, Map<String, Double>> perBucket = new LinkedHashMap<>();
        Set<Long> withoutCpu = new HashSet<>();
        for (Object[] row : rows)
        {
            long bucketStart = ((Number) row[0]).longValue();
            if (row[2] == null)
            {
                withoutCpu.add(bucketStart);
                continue;
            }
            perBucket.computeIfAbsent(bucketStart, b -> new LinkedHashMap<>()).put((String) row[1], ((Number) row[2]).doubleValue());
        }
        withoutCpu.forEach(perBucket::remove);
        return perBucket;
    }

    @Override @Transactional
    public Map<String, List<ContainerLocation>> containerLocations(TimeRange range, List<String> assetIds)
    {
        List<TimeRange> slots = range.split();
        long startMs = toEpochMs(range.start());
        long endMs = toEpochMs(slots.getLast().end());
        StringBuilder sql = new StringBuilder(
            "SELECT DISTINCT " + this.dialect.text(DATA, SERVICE_ID) + " AS container,"
            + " " + this.dialect.text(DATA, "cluster") + " AS cluster,"
            + " " + this.dialect.text(DATA, "namespace") + " AS namespace FROM server_metrics"
            + " WHERE compacted = 1 AND instant_ms >= :start AND instant_ms < :end");
        appendAssetFilter(sql, assetIds);
        sql.append(" ORDER BY container, cluster, namespace");

        Query query = bind(getEntityManager().createNativeQuery(sql.toString()), startMs, endMs, assetIds);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();

        Map<String, List<ContainerLocation>> locations = new LinkedHashMap<>();
        for (Object[] row : rows)
        {
            locations.computeIfAbsent((String) row[0], k -> new ArrayList<>())
                .add(new ContainerLocation((String) row[1], (String) row[2]));
        }
        return locations;
    }

    /*
     * As averageCpuPerBucket: the containers' power summed per instant, then averaged over each bucket weighted by the
     * instants' spans. The parts are in each row's data, so the rows are read rather than aggregated in SQL; power_watts
     * leaves out those of the assets measuring no power.
     */
    @Override @Transactional
    public Map<Long, PowerDraw> averagePowerPerBucket(TimeRange range, List<String> assetIds)
    {
        List<TimeRange> slots = range.split();
        long startMs = toEpochMs(range.start());
        long endMs = toEpochMs(slots.getLast().end());
        long stepMs = range.resolution().toMillis();
        StringBuilder sql = new StringBuilder(
            "SELECT * FROM server_metrics WHERE compacted = 1 AND power_watts IS NOT NULL AND instant_ms >= :start AND instant_ms < :end");
        appendAssetFilter(sql, assetIds);

        Query query = bind(getEntityManager().createNativeQuery(sql.toString(), KubernetesMetricEntity.class), startMs, endMs, assetIds);
        @SuppressWarnings("unchecked")
        List<KubernetesMetricEntity> rows = query.getResultList();

        Map<Long, PowerDraw> powerPerInstant = new TreeMap<>();
        Map<Long, Long> spanPerInstant = new HashMap<>();
        for (KubernetesMetricEntity row : rows)
        {
            powerPerInstant.merge(row.instantMs, row.data.power(), PowerDraw::plus);
            spanPerInstant.merge(row.instantMs, row.windowMs, Math::max);
        }

        Map<Long, PowerDraw> weightedPerBucket = new LinkedHashMap<>();
        Map<Long, Long> spanPerBucket = new HashMap<>();
        powerPerInstant.forEach((instant, power) -> {
            long bucket = startMs + ((instant - startMs) / stepMs) * stepMs;
            long span = spanPerInstant.get(instant);
            weightedPerBucket.merge(bucket, power.times(span), PowerDraw::plus);
            spanPerBucket.merge(bucket, span, Long::sum);
        });

        Map<Long, PowerDraw> perBucket = new LinkedHashMap<>();
        weightedPerBucket.forEach((bucket, weighted) -> {
            long span = spanPerBucket.get(bucket);
            if (span > 0)
                perBucket.put(bucket, weighted.times(1.0 / span));
        });
        return perBucket;
    }

    /* The amounts are in each row's data, so the rows are read rather than aggregated in SQL; data leaves out an empty spend */
    @Override @Transactional
    public Map<Long, Map<String, Money>> spendPerBucket(TimeRange range, List<String> assetIds)
    {
        List<TimeRange> slots = range.split();
        long startMs = toEpochMs(range.start());
        long endMs = toEpochMs(slots.getLast().end());
        long stepMs = range.resolution().toMillis();
        StringBuilder sql = new StringBuilder(
            "SELECT * FROM server_metrics WHERE compacted = 1 AND " + this.dialect.text(DATA, SPEND) + " IS NOT NULL AND instant_ms >= :start AND instant_ms < :end");
        appendAssetFilter(sql, assetIds);

        Query query = bind(getEntityManager().createNativeQuery(sql.toString(), KubernetesMetricEntity.class), startMs, endMs, assetIds);
        @SuppressWarnings("unchecked")
        List<KubernetesMetricEntity> rows = query.getResultList();

        Map<Long, Map<String, Money>> perBucket = new TreeMap<>();
        for (KubernetesMetricEntity row : rows)
        {
            long bucket = startMs + ((row.instantMs - startMs) / stepMs) * stepMs;
            perBucket.computeIfAbsent(bucket, b -> new LinkedHashMap<>()).merge(row.data.serviceId(), row.data.spend(), Money::plus);
        }
        return perBucket;
    }

    @Override @Transactional
    public List<Long> uncompactedBuckets(long stepMs, long beforeMs)
    {
        String bucket = MetricBuckets.expression(stepMs);
        Query query = getEntityManager().createNativeQuery(
            "SELECT DISTINCT " + bucket + " AS bucket FROM server_metrics"
            + " WHERE compacted = 0 AND instant_ms < :before ORDER BY " + bucket);
        query.setParameter("before", beforeMs);
        @SuppressWarnings("unchecked")
        List<Object> rows = query.getResultList();
        return rows.stream().map(row -> ((Number) row).longValue()).toList();
    }

    @Override @Transactional
    public int compactBucket(long bucketStartMs, long stepMs)
    {
        long bucketEndMs = bucketStartMs + stepMs;
        List<KubernetesMetricEntity> rows = this.getEntityManager()
            .createQuery("FROM KubernetesMetricEntity WHERE instantMs >= :start AND instantMs < :end", KubernetesMetricEntity.class)
            .setParameter("start", bucketStartMs)
            .setParameter("end", bucketEndMs)
            .getResultList();
        if (rows.stream().allMatch(row -> row.compacted))
            return 0;

        Map<ContainerKey, List<KubernetesMetricEntity>> byContainer = new LinkedHashMap<>();
        for (KubernetesMetricEntity row : rows)
            byContainer.computeIfAbsent(ContainerKey.of(row), key -> new ArrayList<>()).add(row);

        // Built before the window is cleared out, since they are folded from the rows about to go.
        List<KubernetesMetricEntity> folded = new ArrayList<>(byContainer.size());
        byContainer.forEach((key, samples) -> {
            KubernetesMetricEntity row = new KubernetesMetricEntity();
            row.instantMs = bucketStartMs;
            row.windowMs = samples.stream().mapToLong(sample -> sample.windowMs).sum();
            row.cpuNanocores = weightedMean(samples, sample -> sample.cpuNanocores);
            row.ramBytes = weightedMean(samples, sample -> sample.ramBytes);
            PowerDraw power = weightedPower(samples);
            row.powerWatts = power.isEmpty() ? null : power.totalWatts();
            row.assign(key.asset());
            row.data = key.toData(row.cpuNanocores, row.ramBytes, power, Money.sum(samples.stream().map(sample -> sample.data.spend()).toList()));
            row.compacted = true;
            folded.add(row);
        });

        getEntityManager()
            .createNativeQuery("DELETE FROM server_metrics WHERE instant_ms >= ?1 AND instant_ms < ?2")
            .setParameter(1, bucketStartMs)
            .setParameter(2, bucketEndMs)
            .executeUpdate();
        getEntityManager().clear();

        folded.forEach(this::persist);
        return folded.size();
    }

    private static double weightedMean(List<KubernetesMetricEntity> rows, ToDoubleFunction<KubernetesMetricEntity> value)
    {
        double weighted = 0.0;
        double span = 0.0;
        for (KubernetesMetricEntity row : rows)
        {
            weighted += value.applyAsDouble(row) * row.windowMs;
            span += row.windowMs;
        }
        return span > 0 ? weighted / span : 0.0;
    }


    /**
     * @return the mean of the samples' power weighted by their windows, over the samples that measured some. Readings
     *         covering other components, e.g. when the source's zones changed within the bucket, are kept apart, each
     *         holding its share of the mean: what the samples tell is kept, and left to the evaluation to use
     */
    private static PowerDraw weightedPower(List<KubernetesMetricEntity> samples)
    {
        PowerDraw weighted = PowerDraw.NONE;
        long span = 0;
        for (KubernetesMetricEntity sample : samples)
        {
            if (sample.data.power().isEmpty())
                continue;
            weighted = weighted.plus(sample.data.power().times(sample.windowMs));
            span += sample.windowMs;
        }
        return span > 0 ? weighted.times(1.0 / span) : PowerDraw.NONE;
    }

    private static void appendAssetFilter(StringBuilder sql, List<String> assetIds)
    {
        if (!assetIds.isEmpty()) sql.append(" AND asset_id IN (:assets)");
    }

    private static Query bind(Query query, long startMs, long endMs, List<String> assetIds)
    {
        query.setParameter("start", startMs);
        query.setParameter("end", endMs);
        if (!assetIds.isEmpty()) query.setParameter("assets", assetIds);
        return query;
    }

    private record ContainerKey(
        AssetIdentity asset,
        String serviceId,
        String cluster,
        String namespace,
        String pod
    ) {
        private static ContainerKey of(KubernetesMetricEntity row)
        {
            KubernetesData data = row.data;
            return new ContainerKey(row.identity(), data.serviceId(), data.cluster(), data.namespace(), data.pod());
        }

        private KubernetesData toData(double cpuNanocores, double ramBytes, PowerDraw power, Money spend)
        {
            return new KubernetesData(this.serviceId, this.cluster, this.namespace, this.pod, cpuNanocores, ramBytes, power, spend);
        }
    }
}
