package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.persistence.backend.push.AggregatorProperties;
import tech.illuin.wombat.persistence.backend.push.InferredProfilePush;
import tech.illuin.wombat.persistence.backend.push.PushBackendConfig;
import tech.illuin.wombat.persistence.backend.push.WombatProfileClient;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Records the profiles inferred for the assets over time (e.g. from the nodes of their cluster), so that each part of
 * a range is evaluated with the profile inferred then rather than now, see {@link RecordedVersionHistory}.
 * <p>
 * Every {@code wombat.evaluator.inferred-profiles.recording-interval} (10 minutes by default, {@code off} disables it),
 * the profile inferred now for each asset of the context, as its module's profile-resolver records it, is compared with
 * the one recorded last from its open declared profile: a different one is recorded, from then. The recorded profiles
 * are kept as the resolver writes them, which only it reads back. The profile-resolvers keep what they infer for a
 * while, so a change is seen once they infer again.
 * <p>
 * A worker sends what it infers to its aggregator instead ({@link #store} records it there), since only the worker
 * reaches its environments: the aggregator does not infer the profiles of its workers' assets.
 */
@ApplicationScoped
public class InferredProfileRecorder
{
    private final WombatContextProvider context;
    private final AssetEvaluator evaluator;
    private final AssetProfileHistoryRepository profiles;
    /* The ids of the assets workers declared, which this instance does not infer */
    private final Supplier<Set<String>> workerOwned;
    /* Where a worker sends its profiles; empty when this instance records them */
    private final Optional<InferredProfilePush> push;

    private static final Logger logger = LoggerFactory.getLogger(InferredProfileRecorder.class);

    @Inject
    public InferredProfileRecorder(
        WombatContextProvider context,
        AssetEvaluator evaluator,
        AssetProfileHistoryRepository profiles,
        AssetRepository assets,
        WombatProperties wombat,
        ObjectMapper mapper
    ) {
        this(context, evaluator, profiles, assets::findWorkerOwnedIds, push(wombat, mapper));
    }

    InferredProfileRecorder(
        WombatContextProvider context,
        AssetEvaluator evaluator,
        AssetProfileHistoryRepository profiles,
        Supplier<Set<String>> workerOwned,
        Optional<InferredProfilePush> push
    ) {
        this.context = context;
        this.evaluator = evaluator;
        this.profiles = profiles;
        this.workerOwned = workerOwned;
        this.push = push;
    }

    private static Optional<InferredProfilePush> push(WombatProperties wombat, ObjectMapper mapper)
    {
        if (wombat.mode() != NodeMode.worker)
            return Optional.empty();
        AggregatorProperties aggregator = wombat.worker().aggregator().orElseThrow(() -> new IllegalArgumentException("wombat.worker.aggregator properties must be provided in worker mode"));
        String worker = wombat.worker().id().orElseThrow(() -> new IllegalArgumentException("wombat.worker.id must be provided in worker mode"));
        return Optional.of(new InferredProfilePush(PushBackendConfig.createClient(WombatProfileClient.class, aggregator, mapper), worker));
    }

    @Scheduled(
        identity = "wombat-inferred-profile-recording",
        every = "${wombat.evaluator.inferred-profiles.recording-interval:10m}",
        delayed = "1m",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP
    )
    void scheduled()
    {
        this.record();
    }

    /**
     * Infers the profile of each asset of the context, then records those that changed, or sends them all to the
     * aggregator on a worker.
     */
    public void record()
    {
        Instant now = EnvironmentEntity.now();
        /* A worker declares no asset to itself: an aggregator's workers infer the profiles of theirs */
        Set<String> skipped = this.push.isPresent() ? Set.of() : this.workerOwned.get();
        List<InferredProfileSample> samples = new ArrayList<>();
        for (Asset asset : this.context.provide().assets())
        {
            if (!skipped.contains(asset.identity().id()))
                this.infer(asset).ifPresent(profile -> samples.add(new InferredProfileSample(asset.identity(), now, profile)));
        }

        if (this.push.isPresent())
            this.push.get().push(samples);
        else
            samples.forEach(sample -> this.store(sample.asset().id(), sample.asset().environmentId(), sample.profile(), sample.observedAt()));
    }

    /**
     * Records {@code inferred} as the profile inferred for an asset from its open declared profile, from {@code at}, unless
     * it is already the one recorded last. It is recorded from the start of the declared profile or of the one recorded
     * last at the earliest, should {@code at} come before (e.g. sent late by a worker, or on a clock behind).
     *
     * @return what was done
     */
    public Outcome store(String assetId, String environmentId, RecordedProfile inferred, Instant at)
    {
        Optional<AssetProfileHistory> declared = this.profiles.findOpen(assetId, environmentId, ProfileKind.DECLARED);
        if (declared.isEmpty())
            return Outcome.NO_DECLARED_PROFILE;

        Optional<AssetProfileHistory> open = this.profiles.findOpen(assetId, environmentId, ProfileKind.INFERRED);
        if (open.isPresent() && declared.get().id.equals(open.get().declaredId) && inferred.equals(open.get().recorded()))
            return Outcome.UNCHANGED;

        Instant from = latest(at, declared.get().validFrom);
        if (open.isPresent())
            from = latest(from, open.get().validFrom);
        this.profiles.open(AssetProfileHistory.inferred(declared.get(), inferred, from));
        logger.info("Recorded a new profile inferred for asset {} of environment {} in format {}", assetId, environmentId, inferred.format());
        return Outcome.RECORDED;
    }

    /* One asset failing to be inferred leaves the others recorded */
    @SuppressWarnings("checkstyle:IllegalCatch")
    private Optional<RecordedProfile> infer(Asset asset)
    {
        try {
            return this.evaluator.recordProfile(asset);
        }
        catch (Exception e) {
            logger.warn("Cannot infer the profile of asset {}: {}", asset.identity(), e.getMessage());
            return Optional.empty();
        }
    }

    private static Instant latest(Instant a, Instant b)
    {
        return a.isAfter(b) ? a : b;
    }

    public enum Outcome
    {
        RECORDED,
        UNCHANGED,
        /** The asset has no open declared profile: unknown, deleted, or not declared yet. */
        NO_DECLARED_PROFILE
    }
}
