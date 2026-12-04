package tech.illuin.wombat.engine.impact.llm;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.Query;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;
import tech.illuin.wombat.persistence.compaction.BucketCompactor;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.activity.commons.TimeRange;
import tech.illuin.wombat.core.activity.llm.LLMServiceActivity;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.evaluation.cost.commons.Money;
import tech.illuin.wombat.core.evaluation.impact.llm.LLMMetricResolver;
import tech.illuin.wombat.persistence.dialect.JsonPathDialect;
import tech.illuin.wombat.core.source.data.LLMData;
import tech.illuin.wombat.engine.impact.commons.MetricBuckets;
import tech.illuin.wombat.persistence.model.LLMMetricEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static tech.illuin.wombat.core.activity.commons.TimeRange.toEpochMs;
import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

@ApplicationScoped
public class LLMModelMetricRepository extends Repository<LLMMetricEntity, Long> implements LLMMetricResolver, BucketCompactor
{
    private final JsonPathDialect dialect;

    @Inject
    public LLMModelMetricRepository(JsonPathDialect dialect)
    {
        super(LLMMetricEntity.class);
        this.dialect = dialect;
    }

    public LLMModelMetricRepository()
    {
        this(null);
    }

    @Transactional
    public void save(LLMMetricEntity entity)
    {
        this.persist(entity);
    }

    @Transactional
    public void save(Collection<LLMMetricEntity> entities)
    {
        this.persist(entities);
    }

    @Transactional
    public void deleteByAssetId(String assetId)
    {
        this.getEntityManager()
            .createNativeQuery("DELETE FROM model_metrics WHERE asset_id = ?1")
            .setParameter(1, assetId)
            .executeUpdate();
    }

    @Transactional
    public void deleteByAssetIds(List<String> assetIds)
    {
        if (assetIds.isEmpty())
            return;
        this.getEntityManager()
            .createQuery("DELETE FROM LLMMetricEntity WHERE assetId IN :ids")
            .setParameter("ids", assetIds)
            .executeUpdate();
    }

    @Transactional
    public List<LLMMetricEntity> listByAssetId(String assetId)
    {
        return this.getEntityManager()
            .createQuery("FROM LLMMetricEntity WHERE assetId = :assetId", LLMMetricEntity.class)
            .setParameter("assetId", assetId)
            .getResultList();
    }

    @Transactional
    public long countByAssetId(String assetId)
    {
        return ((Number) this.getEntityManager()
            .createQuery("SELECT COUNT(m) FROM LLMMetricEntity m WHERE m.assetId = :assetId")
            .setParameter("assetId", assetId)
            .getSingleResult()).longValue();
    }

    @Override @Transactional
    public List<Long> uncompactedBuckets(long stepMs, long beforeMs)
    {
        String bucket = MetricBuckets.expression(stepMs);
        Query query = getEntityManager().createNativeQuery(
            "SELECT DISTINCT " + bucket + " AS bucket FROM model_metrics"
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
        List<LLMMetricEntity> rows = this.getEntityManager()
            .createQuery("FROM LLMMetricEntity WHERE instantMs >= :start AND instantMs < :end", LLMMetricEntity.class)
            .setParameter("start", bucketStartMs)
            .setParameter("end", bucketEndMs)
            .getResultList();

        if (rows.stream().allMatch(row -> row.compacted))
            return 0;

        Map<ModelKey, List<LLMMetricEntity>> byModel = new LinkedHashMap<>();
        for (LLMMetricEntity row : rows)
            byModel.computeIfAbsent(ModelKey.of(row), key -> new ArrayList<>()).add(row);

        List<LLMMetricEntity> folded = new ArrayList<>(byModel.size());
        byModel.forEach((key, samples) -> {
            LLMMetricEntity row = new LLMMetricEntity();
            row.instantMs = bucketStartMs;
            TokenUsage tokens = samples.stream().map(sample -> sample.data.tokens()).reduce(TokenUsage.NONE, TokenUsage::plus);
            row.assignTokens(tokens);
            row.requestCount = samples.stream().mapToLong(sample -> sample.requestCount).sum();
            row.assign(key.asset());
            row.data = key.toData(tokens, row.requestCount, Money.sum(samples.stream().map(sample -> sample.data.spend()).toList()));
            row.compacted = true;
            folded.add(row);
        });

        this.getEntityManager()
            .createNativeQuery("DELETE FROM model_metrics WHERE instant_ms >= ?1 AND instant_ms < ?2")
            .setParameter(1, bucketStartMs)
            .setParameter(2, bucketEndMs)
            .executeUpdate();
        this.getEntityManager().clear();

        folded.forEach(this::persist);
        return folded.size();
    }

    @Override @Transactional
    public Map<Long, Map<String, LLMServiceActivity>> serviceActivitiesPerBucket(TimeRange range, String assetId)
    {
        List<TimeRange> slots = range.split();
        long startMs = toEpochMs(range.start());
        long endMs = toEpochMs(slots.getLast().end());
        long stepMs = range.resolution().toMillis();
        String bucket = MetricBuckets.expression(startMs, stepMs);
        String serviceIdCol = this.dialect.text("data", "serviceId");
        String providerCol = this.dialect.text("data", "provider");
        String modelCol = this.dialect.text("data", "model");
        String locationCol = this.dialect.text("data", "location");

        String sql = """
            SELECT %5$s AS bucket, %1$s AS serviceId, %2$s AS provider, %3$s AS model, %4$s AS location,
               SUM(request_count) AS requests,
               SUM(input_tokens) AS inputTokens,
               SUM(cached_input_tokens) AS cachedInputTokens,
               SUM(output_tokens) AS outputTokens
            FROM model_metrics
            WHERE compacted = 1
              AND instant_ms >= :start
              AND instant_ms < :end
              AND asset_id = :assetId
            GROUP BY %5$s, %1$s, %2$s, %3$s, %4$s
            ORDER BY %5$s
        """.formatted(serviceIdCol, providerCol, modelCol, locationCol, bucket);

        Query query = this.getEntityManager().createNativeQuery(sql);
        query.setParameter("start", startMs);
        query.setParameter("end", endMs);
        query.setParameter("assetId", assetId);

        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();

        Map<Long, Map<String, Money>> spend = this.spendPerBucket(startMs, endMs, stepMs, assetId);
        Map<Long, Map<String, LLMServiceActivity>> perBucket = new LinkedHashMap<>();
        for (Object[] row : rows)
        {
            long bucketStart = ((Number) row[0]).longValue();
            String serviceId = (String) row[1];
            ModelProviderId provider = ModelProviderId.of((String) row[2]);
            ModelId model = ModelId.of((String) row[3]);
            String location = (String) row[4];
            Country locationCountry = Country.ofCode(location).orElseThrow(() -> new IllegalArgumentException("Cannot determine country from location: " + location));
            double requests = row[5] != null ? ((Number) row[5]).doubleValue() : 1.0;
            TokenUsage tokens = tokens(row[6], row[7], row[8]);
            /* A service's spend is summed apart, over all its rows: the first of them takes it */
            Money serviceSpend = spend.getOrDefault(bucketStart, new LinkedHashMap<>()).remove(serviceId);

            perBucket.computeIfAbsent(bucketStart, b -> new LinkedHashMap<>()).merge(serviceId, new LLMServiceActivity(provider, model, locationCountry, tokens, requests, serviceSpend),
                (oldVal, newVal) -> new LLMServiceActivity(
                    newVal.provider() != null ? newVal.provider() : oldVal.provider(),
                    newVal.model() != null ? newVal.model() : oldVal.model(),
                    newVal.location() != null ? newVal.location() : oldVal.location(),
                    oldVal.tokens().plus(newVal.tokens()),
                    oldVal.requestCount() + newVal.requestCount(),
                    oldVal.spend().plus(newVal.spend())
                )
            );
        }
        return perBucket;
    }

    /*
     * What each service cost per bucket. The amounts are in each row's data, so the rows are read rather than aggregated
     * in SQL; data leaves out an empty spend.
     */
    private Map<Long, Map<String, Money>> spendPerBucket(long startMs, long endMs, long stepMs, String assetId)
    {
        @SuppressWarnings("unchecked")
        List<LLMMetricEntity> rows = this.getEntityManager()
            .createNativeQuery(
                "SELECT * FROM model_metrics WHERE compacted = 1 AND " + this.dialect.text("data", "spend") + " IS NOT NULL"
                + " AND instant_ms >= :start AND instant_ms < :end AND asset_id = :assetId",
                LLMMetricEntity.class
            )
            .setParameter("start", startMs)
            .setParameter("end", endMs)
            .setParameter("assetId", assetId)
            .getResultList();

        Map<Long, Map<String, Money>> perBucket = new HashMap<>();
        for (LLMMetricEntity row : rows)
        {
            long bucket = startMs + ((row.instantMs - startMs) / stepMs) * stepMs;
            perBucket.computeIfAbsent(bucket, b -> new HashMap<>()).merge(row.data.serviceId(), row.data.spend(), Money::plus);
        }
        return perBucket;
    }

    /* SUM is null when no row of the group measures the kind, which leaves the kind out */
    private static TokenUsage tokens(Object input, Object cachedInput, Object output)
    {
        TokenUsage tokens = TokenUsage.NONE;
        if (input != null)
            tokens = tokens.with(INPUT, ((Number) input).longValue());
        if (cachedInput != null)
            tokens = tokens.with(CACHED_INPUT, ((Number) cachedInput).longValue());
        if (output != null)
            tokens = tokens.with(OUTPUT, ((Number) output).longValue());
        return tokens;
    }

    private record ModelKey(
        AssetIdentity asset,
        String serviceId,
        ModelProviderId provider,
        ModelId model,
        Country location
    ) {
        private static ModelKey of(LLMMetricEntity row)
        {
            LLMData data = row.data;
            return new ModelKey(row.identity(), data.serviceId(), data.provider(), data.model(), data.location());
        }

        private LLMData toData(TokenUsage tokens, long requests, Money spend)
        {
            return new LLMData(this.serviceId, this.provider, this.model, this.location, tokens, requests, spend);
        }
    }
}
