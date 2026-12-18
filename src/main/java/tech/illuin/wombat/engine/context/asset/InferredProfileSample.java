package tech.illuin.wombat.engine.context.asset;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.RecordedOrigin;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;

/**
 * The last profile a worker resolved for an asset, which it sends its aggregator with each declaration: the profile as
 * its module writes it, keeping the type id the aggregator reads it back with, through the same module.
 *
 * @param asset      the asset, with the id the worker knows
 * @param observedAt when it was sent, on the worker's clock
 */
public record InferredProfileSample(
    @NotNull @Valid AssetIdentity asset,
    @NotNull Instant observedAt,
    @NotNull JsonNode profile,
    @NotNull RecordedOrigin origin,
    List<String> warnings
) {
    public InferredProfileSample
    {
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    /**
     * @param mapper the asset mapper, which writes the profile as itself
     */
    public static InferredProfileSample of(Asset asset, ResolvedProfile resolved, Instant at, JsonMapper mapper)
    {
        return new InferredProfileSample(asset.identity(), at, mapper.valueToTree(resolved.profile()), RecordedOrigin.of(resolved.origin()), resolved.warnings());
    }
}
