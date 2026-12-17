package tech.illuin.wombat.engine.context.asset.model;

import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.module.Settings;
import tools.jackson.databind.JsonNode;

import java.util.Optional;

/**
 * An asset whose module is missing, e.g. an extension removed: it is kept as it was read, its profile holding its JSON,
 * which is stored again as is.
 */
public final class UnrecognizedAsset
{
    private UnrecognizedAsset() {}

    /**
     * @param definition the asset's definition, as stored
     */
    public static Asset of(AssetIdentity identity, JsonNode definition)
    {
        String name = identity.assetType();
        int dot = name.lastIndexOf('.');
        AssetType type = dot > 0
            ? AssetType.of(name.substring(0, dot), name.substring(dot + 1), ActivityRegime.UNKNOWN, ServiceFamily.UNKNOWN)
            : AssetType.of("unknown", name, ActivityRegime.UNKNOWN, ServiceFamily.UNKNOWN);
        return new Asset(identity, type, new Definition(definition), Settings.NONE);
    }

    public static boolean is(Asset asset)
    {
        return asset.profile() instanceof Definition;
    }

    /**
     * @return the stored definition of {@code asset}, when its module is missing
     */
    public static Optional<JsonNode> definition(Asset asset)
    {
        return asset.profile() instanceof Definition definition ? Optional.of(definition.json()) : Optional.empty();
    }

    /** The definition of an asset whose module is missing, in the place of its profile. */
    public record Definition(JsonNode json) implements AssetProfile {}
}
