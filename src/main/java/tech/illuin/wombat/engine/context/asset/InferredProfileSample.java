package tech.illuin.wombat.engine.context.asset;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.recorded.RecordedServerProfile;

import java.time.Instant;

/**
 * A profile inferred for an asset, in the core's neutral form: what a worker sends its aggregator with each declaration.
 *
 * @param asset      the asset, with the id the worker knows
 * @param observedAt when it was inferred, on the worker's clock
 */
public record InferredProfileSample(
    @NotNull @Valid AssetIdentity asset,
    @NotNull Instant observedAt,
    @NotNull RecordedServerProfile profile
) {}
