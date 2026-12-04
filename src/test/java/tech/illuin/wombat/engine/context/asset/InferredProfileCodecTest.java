package tech.illuin.wombat.engine.context.asset;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.BareServerProfile.CPU;
import tech.illuin.wombat.core.asset.profile.BareServerProfile.RAM;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.engine.context.asset.InferredProfileCodec.Encoded;
import tech.illuin.wombat.module.kepler.profile.KeplerInferredServerProfile;
import tech.illuin.wombat.module.kepler.profile.KeplerProfileOrigin;
import tech.illuin.wombat.module.kubernetes_api.profile.CloudProvider;
import tech.illuin.wombat.module.kubernetes_api.profile.InferredBareServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.InferredCloudServerProfile;
import tech.illuin.wombat.module.kubernetes_api.profile.KubernetesProfileOrigin;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InferredProfileCodecTest
{
    public static final InferredCloudServerProfile CLOUD = new InferredCloudServerProfile(
        CloudProvider.aws.term(), CloudInstanceId.of("m5.xlarge"), Country.FRANCE, Lifetime.ofMonths(48), 3, KubernetesProfileOrigin.NODES, List.of("2 nodes of another type left out")
    );
    static final InferredBareServerProfile BARE = new InferredBareServerProfile(
        Country.FRANCE, Lifetime.ofMonths(48), new CPU(1, 4, 2, null), new RAM(1, 16), 1, KubernetesProfileOrigin.RESOURCE_QUOTAS, List.of()
    );

    static final KeplerInferredServerProfile KEPLER = new KeplerInferredServerProfile(
        Country.FRANCE, Lifetime.ofMonths(48), new CPU(2, 16, 2, "Intel Xeon Gold 6342"), new RAM(8, 32), null, 4, KeplerProfileOrigin.KEPLER_CPU_INFO, List.of("Memory assumed")
    );

    private final InferredProfileCodec codec = new InferredProfileCodec(List.of(new LLMStaticModule()));

    @Test
    void anInferredProfileIsReadBackAsWritten_withItsOrigin()
    {
        for (AssetProfile profile : List.<AssetProfile>of(CLOUD, BARE, KEPLER))
        {
            Encoded encoded = this.codec.encode(profile).orElseThrow();

            assertEquals(profile.getClass().getName(), encoded.profileClass());
            assertEquals(Optional.of(profile), this.codec.decode(encoded.profileClass(), encoded.profile()));
        }
    }

    @Test
    void aDeclaredProfileIsNotWritten()
    {
        LLMStaticProfile declared = new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), Country.FRANCE, 1000, 500, List.of(new ConstantScenario()));

        assertEquals(Optional.empty(), this.codec.encode(declared));
    }

    @Test
    void onlyInferredProfilesAreReadBack()
    {
        String profile = this.codec.encode(CLOUD).orElseThrow().profile();

        assertEquals(Optional.empty(), this.codec.decode(LLMStaticProfile.class.getName(), profile));
        assertEquals(Optional.empty(), this.codec.decode(String.class.getName(), "\"text\""));
        assertEquals(Optional.empty(), this.codec.decode("acme.RemovedProfile", profile));
    }

    @Test
    void anOriginIsOnlyReadBackAsAProfileOrigin()
    {
        String profile = this.codec.encode(CLOUD).orElseThrow().profile()
            .replace(KubernetesProfileOrigin.class.getName(), DayOfWeek.class.getName())
            .replace("\"NODES\"", "\"MONDAY\"");
        assertTrue(profile.contains(DayOfWeek.class.getName()), profile);

        assertEquals(Optional.empty(), this.codec.decode(CLOUD.getClass().getName(), profile));
    }

    @Test
    void sameTellsWhetherTwoWrittenProfilesAreTheSameProfile()
    {
        Encoded cloud = this.codec.encode(CLOUD).orElseThrow();
        Encoded reformatted = new Encoded(cloud.profileClass(), cloud.profile().replace(",", ", "));

        assertTrue(this.codec.same(cloud, reformatted));
        assertFalse(this.codec.same(cloud, this.codec.encode(BARE).orElseThrow()));
        assertFalse(this.codec.same(cloud, this.codec.encode(new InferredCloudServerProfile(
            CloudProvider.aws.term(), CloudInstanceId.of("m5.xlarge"), Country.FRANCE, Lifetime.ofMonths(48), 4, KubernetesProfileOrigin.NODES, CLOUD.warnings()
        )).orElseThrow()));
    }
}
