package tech.illuin.wombat.engine.module.library.kubernetes_simulated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.kubernetes.CloudServerProfile;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;

public record KubernetesSimulatedCloudProfile(
    @NotNull ServerProviderId provider,
    @NotNull CloudInstanceId instanceType,
    @NotNull Country location,
    @NotNull Lifetime lifespan,
    @Positive int nodeCount
) implements KubernetesSimulatedProfile, CloudServerProfile
{
    public KubernetesSimulatedCloudProfile
    {
        if (nodeCount <= 0)
            nodeCount = 1;
    }

    public KubernetesSimulatedCloudProfile(
        ServerProviderId provider,
        CloudInstanceId instanceType,
        Country location,
        Lifetime lifespan
    ) {
        this(provider, instanceType, location, lifespan, 1);
    }
}
