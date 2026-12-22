package tech.illuin.wombat.engine.context.asset.persistence;

import tech.illuin.wombat.core.module.Settings;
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
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusSettings;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusProfile;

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
        Asset asset = Asset.of(AssetIdentity.of("k", "env", KubernetesAPIModule.TYPE), KubernetesAPIModule.TYPE, new KubernetesAPICloudProfile(ServerProviderId.of("aws"), CloudInstanceId.of("c5.large"), FRANCE, Lifetime.ofYears(5), 1), new KubernetesAPISettings(new SecretKey("kubeconfig"), Set.of("ns"), Optional.of("ctx"), Optional.of(Duration.ofSeconds(5)), Period.ofSeconds(3)));

        assertEquals(asset, this.roundTrip(asset));
    }

    @Test
    void llmStaticAsset_survivesARoundTrip()
    {
        Asset asset = Asset.of(AssetIdentity.of("s", "env", LLMStaticModule.TYPE), LLMStaticModule.TYPE, new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(
                new ConstantScenario()
            )), Settings.NONE);
        assertEquals(asset, this.roundTrip(asset));
    }

    @Test
    void llmPrometheusAsset_survivesARoundTrip()
    {
        Asset asset = Asset.of(AssetIdentity.of("p", "env", LLMPrometheusModule.TYPE), LLMPrometheusModule.TYPE, new LLMPrometheusProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, new LLMPrometheusProfile.DynamicProfile("q")), new LLMPrometheusSettings("http://prometheus", "http://proxy:8080", "user", SecretKey.of("PROM_PASSWORD"), Period.ofSeconds(7)));
        assertEquals(asset, this.roundTrip(asset));
    }

    @Test
    void storedJson_carriesTheAssetTypeDiscriminator()
    {
        Asset asset = Asset.of(AssetIdentity.of("s", "env", LLMStaticModule.TYPE), LLMStaticModule.TYPE, new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(
                new ConstantScenario()
            )), Settings.NONE);

        String json = this.converter.convertToDatabaseColumn(asset);

        assertTrue(json.contains("\"type\":\"" + LLMStaticModule.TYPE.name() + "\""), json);
    }

    @Test
    void unrecognizedAsset_deserializesSafelyAndPreservesRawJson()
    {
        String rawJson = "{\"type\":\"tech.illuin.dropped.Asset\",\"id\":\"unrec-1\",\"environment-id\":\"env-1\",\"name\":\"Dropped Module Asset\",\"extraField\":\"keep-me\"}";

        Asset parsed = this.converter.convertToEntityAttribute(rawJson);
        assertTrue(UnrecognizedAsset.is(parsed));

        Asset unrecognized = parsed;
        assertEquals("unrec-1", unrecognized.identity().id());
        assertEquals("env-1", unrecognized.identity().environmentId());
        assertEquals("tech.illuin.dropped.Asset", unrecognized.identity().assetType());
        assertEquals(rawJson, UnrecognizedAsset.definition(unrecognized).orElseThrow().toString());
        assertEquals("tech.illuin.dropped.Asset", unrecognized.type().name());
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
