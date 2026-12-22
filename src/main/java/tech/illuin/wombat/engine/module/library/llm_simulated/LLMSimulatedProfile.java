package tech.illuin.wombat.engine.module.library.llm_simulated;

import tech.illuin.wombat.engine.module.library.SimulatedProfile;
import jakarta.validation.constraints.NotNull;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.llm.LLMProfile;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;

public record LLMSimulatedProfile(
    @NotNull ModelProviderId provider,
    @NotNull ModelId model,
    @NotNull Country location
) implements LLMProfile, SimulatedProfile {}
