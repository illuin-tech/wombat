package tech.illuin.wombat.engine.context.asset;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedServerProfile;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.engine.context.asset.persistence.AssetHistoryRow;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetInferredProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Records the profiles inferred for the assets over time, those that changed, so that each period is evaluated with the
 * one inferred then: the aggregator samples those of its own assets, and is sent those of a worker's assets with its
 * declaration ({@link #infer}, {@link #store}).
 */
@ApplicationScoped
public class InferredProfileRecorder
{
    private final WombatContextProvider context;
    private final AssetEvaluator evaluator;
    private final AssetInferredProfileHistoryRepository inferred;
    private final AssetProfileHistoryRepository profiles;
    private final AssetRepository assets;
    private final JsonMapper mapper;
    private final boolean worker;

    private static final Logger logger = LoggerFactory.getLogger(InferredProfileRecorder.class);

    public InferredProfileRecorder(
        WombatContextProvider context,
        AssetEvaluator evaluator,
        AssetInferredProfileHistoryRepository inferred,
        AssetProfileHistoryRepository profiles,
        AssetRepository assets,
        JsonMapper mapper,
        WombatProperties wombat
    ) {
        this.context = context;
        this.evaluator = evaluator;
        this.inferred = inferred;
        this.profiles = profiles;
        this.assets = assets;
        this.mapper = mapper;
        this.worker = wombat.mode() == NodeMode.worker;
    }

    @Scheduled(
        identity = "wombat-inferred-profile-recording",
        every = "${wombat.evaluator.inferred-profiles.recording-interval:1h}",
        delayed = "1m",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP
    )
    void scheduled()
    {
        /* A worker sends its profiles with each declaration */
        if (!this.worker)
            this.record();
    }

    /**
     * Infers the profile of each asset of the aggregator's own, and records those that changed. The assets of the
     * workers are left to them: this instance cannot reach their infrastructure.
     */
    public void record()
    {
        Set<String> workers = this.assets.findWorkerOwnedIds();
        Instant now = EnvironmentEntity.now();
        for (InferredProfileSample sample : this.infer(asset -> !workers.contains(asset.identity().id()), now))
            this.store(sample.asset().id(), sample.asset().environmentId(), sample.profile(), sample.observedAt());
    }

    /**
     * @return the profile inferred now for each asset of the context {@code included} accepts, which its module infers
     */
    public List<InferredProfileSample> infer(Predicate<Asset> included, Instant now)
    {
        List<InferredProfileSample> samples = new ArrayList<>();
        for (Asset asset : this.context.provide().assets())
        {
            if (included.test(asset))
                this.inferNow(asset).ifPresent(profile -> samples.add(new InferredProfileSample(asset.identity(), now, profile)));
        }
        return samples;
    }

    /**
     * Records {@code inferred} as the profile inferred for an asset from {@code at}, unless it is the last one recorded.
     * It is recorded from the last row at the earliest, should {@code at} come before (e.g. sent late by a worker, or on a
     * clock behind), so that it never reaches back past an edit.
     *
     * @return what was done
     */
    @Transactional
    public Outcome store(String assetId, String environmentId, RecordedServerProfile inferred, Instant at)
    {
        if (this.profiles.findLatest(assetId, environmentId).isEmpty())
            return Outcome.UNKNOWN_ASSET;

        String profile = this.write(inferred);
        Optional<AssetInferredProfileHistory> last = this.inferred.findLatest(assetId, environmentId);
        if (last.map(AssetHistoryRow::value).filter(profile::equals).isPresent())
            return Outcome.UNCHANGED;

        Instant from = last.map(row -> row.validFrom.isAfter(at) ? row.validFrom : at).orElse(at);
        this.inferred.append(AssetInferredProfileHistory.of(assetId, environmentId, from, profile));
        logger.info("Recorded a new profile inferred for asset {} of environment {}", assetId, environmentId);
        return Outcome.RECORDED;
    }

    /* One asset failing to be inferred leaves the others recorded */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<RecordedServerProfile> inferNow(Asset asset)
    {
        try {
            return this.evaluator.recordProfile(asset);
        }
        catch (Exception e) {
            logger.warn("Cannot infer the profile of asset {}: {}", asset.identity(), e.getMessage());
            return Optional.empty();
        }
    }

    private String write(RecordedServerProfile profile)
    {
        try {
            return this.mapper.writerFor(RecordedServerProfile.class).writeValueAsString(profile);
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to write an inferred profile", e);
        }
    }

    public enum Outcome
    {
        RECORDED,
        UNCHANGED,
        /** The asset has no history: unknown, or not declared yet. */
        UNKNOWN_ASSET
    }
}
