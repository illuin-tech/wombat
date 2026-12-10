package tech.illuin.wombat.engine.context.asset;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.RecordedProfile;

import java.time.Instant;

/**
 * A profile inferred for an asset, as its module's profile-resolver recorded it: what a worker pushes to its aggregator.
 *
 * @param asset      the asset, with the id the worker knows
 * @param observedAt when it was inferred, on the worker's clock
 * @param profile    the profile, in the format its module recorded it in, which only the module reads
 */
public record InferredProfileSample(
    @NotNull @Valid AssetIdentity asset,
    @NotNull Instant observedAt,
    @NotNull RecordedProfile profile
) {}
