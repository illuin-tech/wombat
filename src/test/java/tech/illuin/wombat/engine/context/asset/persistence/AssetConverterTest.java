package tech.illuin.wombat.engine.context.asset.persistence;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.module.WombatModule;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIAsset;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusAsset;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusProfile;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class AssetConverterTest
{
    private final AssetConverter converter = converter();

    @Test
    void kubernetesAsset_survivesARoundTrip()
    {
        KubernetesAPIAsset asset = new KubernetesAPIAsset(
            AssetIdentity.of("k", "env", KubernetesAPIModule.TYPE),
            new SecretKey("kubeconfig"), Set.of("ns"), Optional.of("ctx"), Optional.of(Duration.ofSeconds(5)), Period.ofSeconds(3),
            new KubernetesAPICloudProfile(ServerProviderId.of("aws"), CloudInstanceId.of("c5.large"), FRANCE, Lifetime.ofYears(5))
        );

        assertEquals(asset, this.roundTrip(asset));
    }

    @Test
    void llmStaticAsset_survivesARoundTrip()
    {
        LLMStaticAsset asset = new LLMStaticAsset(
            AssetIdentity.of("s", "env", LLMStaticModule.TYPE),
            new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(
                new ConstantScenario()
            ))
        );
        assertEquals(asset, this.roundTrip(asset));
    }

    @Test
    void llmPrometheusAsset_survivesARoundTrip()
    {
        LLMPrometheusAsset asset = new LLMPrometheusAsset(
            AssetIdentity.of("p", "env", LLMPrometheusModule.TYPE),
            "http://prometheus", "http://proxy:8080", "user", SecretKey.of("PROM_PASSWORD"), Period.ofSeconds(7),
            new LLMPrometheusProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, new LLMPrometheusProfile.DynamicProfile("q"))
        );
        assertEquals(asset, this.roundTrip(asset));
    }

    @Test
    void storedJson_carriesTheAssetTypeDiscriminator()
    {
        LLMStaticAsset asset = new LLMStaticAsset(
            AssetIdentity.of("s", "env", LLMStaticModule.TYPE),
            new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(
                new ConstantScenario()
            ))
        );

        String json = this.converter.convertToDatabaseColumn(asset);

        assertTrue(json.contains("\"type\":\"" + LLMStaticModule.TYPE.name() + "\""), json);
    }

    @Test
    void unrecognizedAsset_deserializesSafelyAndPreservesRawJson()
    {
        String rawJson = "{\"type\":\"tech.illuin.dropped.Asset\",\"id\":\"unrec-1\",\"environment-id\":\"env-1\",\"name\":\"Dropped Module Asset\",\"extraField\":\"keep-me\"}";

        Asset parsed = this.converter.convertToEntityAttribute(rawJson);
        assertInstanceOf(UnrecognizedAsset.class, parsed);

        UnrecognizedAsset unrecognized = (UnrecognizedAsset) parsed;
        assertEquals("unrec-1", unrecognized.identity().id());
        assertEquals("env-1", unrecognized.identity().environmentId());
        assertEquals("tech.illuin.dropped.Asset", unrecognized.rawType());
        assertEquals(rawJson, unrecognized.rawJson());
        assertEquals("tech.illuin.wombat-core.unknown", unrecognized.type().name());
        assertEquals(ActivityRegime.UNKNOWN, unrecognized.type().regime());
        assertEquals(ServiceFamily.UNKNOWN, unrecognized.type().family());
        assertNotNull(unrecognized.profile());

        String serialized = this.converter.convertToDatabaseColumn(unrecognized);
        assertEquals(rawJson, serialized);
    }

    @Test
    void nullsPassThroughUntouched()
    {
        assertNull(this.converter.convertToDatabaseColumn(null));
        assertNull(this.converter.convertToEntityAttribute(null));
        assertNull(this.converter.convertToEntityAttribute("  "));
    }

    private Asset roundTrip(Asset asset)
    {
        return this.converter.convertToEntityAttribute(this.converter.convertToDatabaseColumn(asset));
    }

    private static AssetConverter converter()
    {
        AssetConverter converter = new AssetConverter();
        converter.mapper = new WombatModuleConfig().provideJsonMapper(modules());
        return converter;
    }

    private static List<WombatModule> modules()
    {
        return List.of(
            new KubernetesAPIModule(),
            new LLMPrometheusModule(),
            new LLMStaticModule()
        );
    }
}
