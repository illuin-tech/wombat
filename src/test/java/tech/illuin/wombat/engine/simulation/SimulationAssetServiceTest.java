package tech.illuin.wombat.engine.simulation;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.Profile;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.context.InMemoryVersionHistory;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.engine.context.SlugHelper;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIInferredProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class SimulationAssetServiceTest
{
    @Test
    void uniqueId_suffixesATakenId()
    {
        assertEquals("chatbot", SimulationAssetService.uniqueId("chatbot", Set.of()));
        assertEquals("chatbot-2", SimulationAssetService.uniqueId("chatbot", Set.of("chatbot")));
        assertEquals("chatbot-3", SimulationAssetService.uniqueId("chatbot", Set.of("chatbot", "chatbot-2")));
    }

    @Test
    void uniqueId_staysWithinTheMaximumLength()
    {
        String longest = "x".repeat(SlugHelper.MAX_LENGTH);

        assertEquals("x".repeat(SlugHelper.MAX_LENGTH - 2) + "-2", SimulationAssetService.uniqueId(longest, Set.of(longest)));
    }

    @Test
    void identity_isApartFromEveryEnvironment()
    {
        assertEquals(AssetIdentity.of("chatbot", "simulation:what-if", "acme.llm"), SimulationAssetService.identity("what-if", "chatbot", "acme.llm"));
    }

    @Test
    void settled_takesTheProfileLastResolvedForASourceLeavingItToInfer()
    {
        InMemoryVersionHistory history = new InMemoryVersionHistory();
        Asset source = cluster(KubernetesAPIInferredProfile.DEFAULT);
        history.submit(source, new ResolvedProfile(DECLARED, KubernetesProfileOrigin.NODES, List.of()), Instant.EPOCH);

        assertEquals(DECLARED, SimulationAssetService.settled(source, history, Instant.EPOCH).profile());
    }

    @Test
    void settled_keepsTheSource_whenNothingWasResolved_orItDeclaresItsProfile()
    {
        Asset inferable = cluster(KubernetesAPIInferredProfile.DEFAULT);
        Asset declared = cluster(DECLARED);

        assertSame(inferable, SimulationAssetService.settled(inferable, new InMemoryVersionHistory(), Instant.EPOCH));
        assertSame(declared, SimulationAssetService.settled(declared, new InMemoryVersionHistory(), Instant.EPOCH));
    }

    private static final KubernetesAPICloudProfile DECLARED = new KubernetesAPICloudProfile(ServerProviderId.of("aws"), CloudInstanceId.of("m5.large"), FRANCE, Lifetime.ofYears(5), 3);

    private static Asset cluster(Profile profile)
    {
        return Asset.of(
            AssetIdentity.of("k8s", "e1", KubernetesAPIModule.TYPE),
            KubernetesAPIModule.TYPE,
            profile,
            new KubernetesAPISettings(SecretKey.of("KUBECONFIG"), Set.of(), Optional.empty(), Optional.empty(), Period.ZERO)
        );
    }
}
