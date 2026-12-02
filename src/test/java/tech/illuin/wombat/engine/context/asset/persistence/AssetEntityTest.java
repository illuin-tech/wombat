package tech.illuin.wombat.engine.context.asset.persistence;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIAsset;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class AssetEntityTest
{
    @Test
    void kubernetesPropertiesRoundTripThroughTheEntity()
    {
        KubernetesAPIAsset props = new KubernetesAPIAsset(
            AssetIdentity.of("k", "env", KubernetesAPIModule.TYPE),
            new SecretKey("kubeconfig"), Set.of("ns"), Optional.of("ctx"), Optional.of(Duration.ofSeconds(5)), Period.ofSeconds(3),
            new KubernetesAPICloudProfile(ServerProviderId.of("aws"), CloudInstanceId.of("c5.large"), FRANCE, Lifetime.ofYears(5))
        );

        AssetEntity entity = AssetEntity.from("env", props);

        assertEquals("env", entity.environmentId);
        assertEquals(KubernetesAPIModule.TYPE.name(), entity.type);
        assertEquals(props, entity.toProperties());
    }

    @Test
    void llmStaticPropertiesRoundTripThroughTheEntity()
    {
        LLMStaticAsset props = new LLMStaticAsset(
            AssetIdentity.of("s", "env", LLMStaticModule.TYPE),
            new LLMStaticProfile(
                ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500,
                List.of(new ConstantScenario())
            )
        );

        AssetEntity entity = AssetEntity.from("env", props);

        assertEquals(LLMStaticModule.TYPE.name(), entity.type);
        assertEquals(props, entity.toProperties());
    }

    @Test
    void llmPrometheusPropertiesRoundTripThroughTheEntity()
    {
        LLMPrometheusAsset props = new LLMPrometheusAsset(
            AssetIdentity.of("p", "env", LLMPrometheusModule.TYPE),
            "http://prometheus", "http://proxy:8080", "user", SecretKey.of("PROM_PASSWORD"), Period.ofSeconds(7),
            new LLMPrometheusProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, new LLMPrometheusProfile.DynamicProfile("q"))
        );

        AssetEntity entity = AssetEntity.from("env", props);

        assertEquals(LLMPrometheusModule.TYPE.name(), entity.type);
        assertEquals(props, entity.toProperties());
    }
}
