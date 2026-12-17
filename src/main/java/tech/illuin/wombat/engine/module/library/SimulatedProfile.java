package tech.illuin.wombat.engine.module.library;

import tech.illuin.wombat.core.asset.profile.AssetProfile;

/**
 * The profile of an asset-type that only exists within a stateless simulation request: no environment declares one.
 */
public interface SimulatedProfile extends AssetProfile {}
