package tech.illuin.wombat.engine.context.asset;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.commons.WombatProperties;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.context.WombatContextProvider;
import tech.illuin.wombat.core.evaluation.AssetEvaluator;
import tech.illuin.wombat.engine.context.asset.InferredProfileCodec.Encoded;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetProfileHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.ProfileKind;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;

import java.time.Instant;
import java.util.Optional;

/**
 * Records the profiles inferred for the assets over time (e.g. from the nodes of their cluster), so that each part of
 * a range is evaluated with the profile inferred then rather than now, see {@link RecordedProfileHistory}.
 * <p>
 * Every few minutes, the profile inferred now for each asset of the context is compared with its open inferred period:
 * a different one opens a new period, from now. The profile-resolvers keep what they infer for a while, so a change is
 * seen once they infer again. Workers record nothing: they evaluate nothing.
 */
@ApplicationScoped
public class InferredProfileRecorder
{
    private final WombatContextProvider context;
    private final AssetEvaluator evaluator;
    private final AssetProfileHistoryRepository profiles;
    private final InferredProfileCodec codec;
    private final boolean enabled;

    private static final Logger logger = LoggerFactory.getLogger(InferredProfileRecorder.class);

    public InferredProfileRecorder(
        WombatContextProvider context,
        AssetEvaluator evaluator,
        AssetProfileHistoryRepository profiles,
        InferredProfileCodec codec,
        WombatProperties wombat
    ) {
        this(context, evaluator, profiles, codec, wombat.mode() != NodeMode.worker);
    }

    InferredProfileRecorder(
        WombatContextProvider context,
        AssetEvaluator evaluator,
        AssetProfileHistoryRepository profiles,
        InferredProfileCodec codec,
        boolean enabled
    ) {
        this.context = context;
        this.evaluator = evaluator;
        this.profiles = profiles;
        this.codec = codec;
        this.enabled = enabled;
    }

    @Scheduled(
        identity = "wombat-inferred-profile-recording",
        every = "10m",
        delayed = "1m",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP
    )
    void scheduled()
    {
        if (this.enabled)
            this.record();
    }

    public void record()
    {
        for (Asset asset : this.context.provide().assets())
            this.record(asset, EnvironmentEntity.now());
    }

    /* One asset failing to be inferred leaves the others recorded */
    @SuppressWarnings("checkstyle:IllegalCatch")
    void record(Asset asset, Instant now)
    {
        try {
            Optional<AssetProfile> inferred = this.evaluator.inferProfile(asset);
            Optional<Encoded> encoded = inferred.flatMap(this.codec::encode);
            if (encoded.isEmpty())
                return;
            Optional<AssetProfileHistory> declared = this.profiles.findOpen(asset.identity().id(), asset.identity().environmentId(), ProfileKind.DECLARED);
            if (declared.isEmpty())
                return;

            Optional<AssetProfileHistory> open = this.profiles.findOpen(asset.identity().id(), asset.identity().environmentId(), ProfileKind.INFERRED);
            if (open.isPresent() && declared.get().id.equals(open.get().declaredId) && this.codec.same(new Encoded(open.get().profileClass, open.get().profile), encoded.get()))
                return;

            this.profiles.open(AssetProfileHistory.inferred(declared.get(), encoded.get().profileClass(), encoded.get().profile(), now));
            logger.info("Recorded a new profile inferred for asset {}: {}", asset.identity(), encoded.get().profileClass());
        }
        catch (Exception e) {
            logger.warn("Cannot record the profile inferred for asset {}: {}", asset.identity(), e.getMessage());
        }
    }
}
