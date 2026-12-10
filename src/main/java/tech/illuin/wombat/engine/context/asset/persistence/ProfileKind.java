package tech.illuin.wombat.engine.context.asset.persistence;

/**
 * Where the profile of an {@link AssetProfileHistory} period comes from.
 */
public enum ProfileKind
{
    /** Declared by the asset's definition. */
    DECLARED,
    /** Inferred from a declared profile asking for it, e.g. from the nodes of a cluster, as its module recorded it. */
    INFERRED
}
