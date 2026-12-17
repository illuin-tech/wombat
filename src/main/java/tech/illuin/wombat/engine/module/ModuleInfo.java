package tech.illuin.wombat.engine.module;

import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.type.ModuleType;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.module.registry.ModuleMetadata.Feature;
import tech.illuin.wombat.engine.module.registry.ModuleMetadata.Kind;
import tech.illuin.wombat.engine.module.registry.ModuleMetadata.Source;

import java.util.Set;

/**
 * A module as the API serves it: its registry state ({@link tech.illuin.wombat.engine.module.registry.ModuleMetadata}),
 * and whether the running core holds it.
 *
 * @param type        as the module advertised it when last detected, for a missing one
 * @param kind        whether the module defines an asset-type, or serves a whole family
 * @param profileClass null when the serving instance does not detect the module, and for a family module
 * @param enabled     the registry state, which the asset pickers follow at once
 * @param deployed    whether the core running on the serving instance holds the module
 * @param pending     whether the latest deployment does not hold the registry state yet, until a redeploy: its toggle,
 *                    or its place, see {@link DeploymentInfo#moved()}; never for a missing module, which a redeploy
 *                    cannot bring in
 * @param missing     whether no live instance detects the module any more, e.g. its extension jar was removed
 * @param source      null when the serving instance does not detect the module
 * @param ordering    the place of the module in the order of the modules, from 1, which the next core deployed follows:
 *                    the family modules of a family are tried in that order; null for a module not placed yet
 * @param provides    empty when the serving instance does not detect the module
 * @param vocabulary  the vocabulary the module declares, see {@code api/terms} for its terms; null when it declares
 *                    none, or the serving instance does not detect it
 * @param assetCount  the number of assets of this type, soft-deleted ones aside
 * @param description what the module is for, in Markdown; null when it has none, or the serving instance does not
 *                    detect it
 */
public record ModuleInfo(
    ModuleType type,
    Kind kind,
    Class<? extends AssetProfile> profileClass,
    boolean enabled,
    boolean creatable,
    boolean deployed,
    boolean pending,
    boolean missing,
    Source source,
    Integer ordering,
    Set<Feature> provides,
    Vocabulary vocabulary,
    long assetCount,
    String description
) {}
