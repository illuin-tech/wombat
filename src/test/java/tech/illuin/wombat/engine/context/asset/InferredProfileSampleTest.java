package tech.illuin.wombat.engine.context.asset;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.profile.RecordedOrigin;
import tech.illuin.wombat.core.asset.profile.ResolvedProfile;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.CPU;
import tech.illuin.wombat.core.asset.profile.kubernetes.BareServerProfile.RAM;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIInferredProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class InferredProfileSampleTest
{
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new KubernetesAPIModule()));
    private static final Asset ASSET = Asset.of(
        AssetIdentity.of("k8s", "e1", KubernetesAPIModule.TYPE),
        KubernetesAPIModule.TYPE,
        KubernetesAPIInferredProfile.DEFAULT,
        new KubernetesAPISettings(SecretKey.of("KUBECONFIG"), Set.of(), Optional.empty(), Optional.empty(), Period.ZERO)
    );

    /* What a worker sends and the aggregator reads with the module: a bare server would read back as a cloud one without its type */
    @Test
    void travelsWithTheProfileAsItsModuleWritesIt()
    {
        KubernetesAPIBareServerProfile bare = new KubernetesAPIBareServerProfile(FRANCE, Lifetime.ofYears(5), new CPU(1, 4, 2, null), new RAM(1, 32), null, null, null, 3);
        InferredProfileSample sent = InferredProfileSample.of(ASSET, new ResolvedProfile(bare, KubernetesProfileOrigin.NODES, List.of("assumed")), Instant.EPOCH, MAPPER);

        InferredProfileSample received = MAPPER.readValue(MAPPER.writeValueAsString(sent), InferredProfileSample.class);
        ObjectNode node = MAPPER.valueToTree(ASSET);
        node.set("profile", received.profile());

        assertEquals(bare, MAPPER.treeToValue(node, Asset.class).profile());
        assertEquals(RecordedOrigin.of(KubernetesProfileOrigin.NODES), received.origin());
        assertEquals(List.of("assumed"), received.warnings());
    }
}
