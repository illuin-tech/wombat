package tech.illuin.wombat.engine.context.asset.model;

import tech.illuin.wombat.core.module.Settings;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusModule;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusSettings;
import tech.illuin.wombat.module.llm_prometheus.LLMPrometheusProfile;

import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class AssetInfoTest
{
    private JsonMapper mapper;

    @BeforeEach
    void setUp()
    {
        mapper = new WombatModuleConfig().provideJsonMapper(List.of(new KubernetesAPIModule(), new LLMPrometheusModule(), new LLMStaticModule()));
    }

    @Test
    void exposesKubernetesConnectionProfileAndTimestamps() throws Exception
    {
        KubernetesAPICloudProfile profile = new KubernetesAPICloudProfile(ServerProviderId.of("aws"), CloudInstanceId.of("c5.large"), FRANCE, Lifetime.ofYears(5));
        AssetEntity entity = stamp(AssetEntity.from("env", Asset.of(AssetIdentity.of("k", "env", KubernetesAPIModule.TYPE), KubernetesAPIModule.TYPE, profile, new KubernetesAPISettings(new SecretKey("kubeconfig"), Set.of("ns"), Optional.empty(), Optional.empty(), Period.ZERO))));

        entity.name = "K";
        AssetInfo info = AssetInfo.from(entity);

        assertEquals(entity.properties, info.properties());
        Asset k8s = info.properties();
        assertEquals("k", k8s.identity().id());
        assertEquals(Set.of("ns"), assertInstanceOf(KubernetesAPISettings.class, k8s.settings()).namespaces());
        assertEquals(profile, k8s.profile());
        assertEquals("uuid", info.uuid());
        assertEquals(Instant.ofEpochMilli(1), info.createdAt());
        assertEquals(Instant.ofEpochMilli(2), info.updatedAt());
        assertNull(info.deletedAt());

        JsonNode json = mapper.readTree(mapper.writeValueAsString(info));
        assertEquals("k", json.get("id").asText());
        assertEquals("env", json.get("environmentId").asText());
        assertEquals("K", json.get("name").asText());
        assertEquals(KubernetesAPIModule.TYPE.name(), json.get("type").asText());
        assertEquals("kubeconfig", json.at("/settings/auth/key").asText());
        assertEquals("ns", json.at("/settings/namespaces/0").asText());
        assertEquals("wombat:c5.large", json.get("profile").get("instanceType").asText());
        assertFalse(json.has("environment-id"));
        assertFalse(json.get("profile").has("instance-type"));
        assertEquals("uuid", json.get("uuid").asText());
        assertTrue(json.has("createdAt"));
        assertTrue(json.has("updatedAt"));
        assertFalse(json.has("deletedAt"));
    }

    @Test
    void exposesPrometheusUrlAndUsernameButNeverACredential() throws Exception
    {
        LLMPrometheusProfile profile = new LLMPrometheusProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE,
            new LLMPrometheusProfile.DynamicProfile("q"));
        AssetEntity entity = stamp(AssetEntity.from("env", Asset.of(AssetIdentity.of("p", "env", LLMPrometheusModule.TYPE), LLMPrometheusModule.TYPE, profile, new LLMPrometheusSettings("http://prometheus", null, "user", SecretKey.of("PROM_PASSWORD"), Period.ofSeconds(5)))));

        AssetInfo info = AssetInfo.from(entity);

        LLMPrometheusSettings settings = assertInstanceOf(LLMPrometheusSettings.class, info.properties().settings());
        assertEquals("http://prometheus", settings.prometheusUrl());
        assertEquals("user", settings.username());
        assertEquals(profile, info.properties().profile());

        JsonNode json = mapper.readTree(mapper.writeValueAsString(info));
        assertEquals("http://prometheus", json.at("/settings/prometheusUrl").asText());
        assertEquals("user", json.at("/settings/username").asText());
        assertEquals("PROM_PASSWORD", json.at("/settings/passwordKey").asText());
        assertFalse(json.get("settings").has("password"));
        // The asset itself only carries `PROM_PASSWORD`, the variable name — the password lives in the environment
        // and is read at scrape time, so there is nothing for the API to leak.
    }

    @Test
    void exposesStaticProfileWithoutConnectionFields() throws Exception
    {
        LLMStaticProfile profile = new LLMStaticProfile(
            ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500,
            List.of(new ConstantScenario())
        );
        AssetEntity entity = stamp(AssetEntity.from("env", Asset.of(AssetIdentity.of("s", "env", LLMStaticModule.TYPE), LLMStaticModule.TYPE, profile, Settings.NONE)));

        entity.name = "S";
        AssetInfo info = AssetInfo.from(entity);

        assertInstanceOf(Asset.class, info.properties());
        assertEquals(profile, info.properties().profile());

        JsonNode json = mapper.readTree(mapper.writeValueAsString(info));
        assertEquals("s", json.get("id").asText());
        assertEquals("S", json.get("name").asText());
        assertEquals(LLMStaticModule.TYPE.name(), json.get("type").asText());
        assertFalse(json.has("settings"));
    }

    @Test
    void serializesDynamicModuleAssetTransparently() throws Exception
    {
        AssetType type = AssetType.of("tech.illuin", "custom", ActivityRegime.MEASURED, ServiceFamily.LLM);
        AssetEntity entity = stamp(AssetEntity.from("env", Asset.of(AssetIdentity.of("dyn1", "env", type), type, new DynamicProfile("prof-1", "test-val"), new DynamicSettings("custom-value"))));
        entity.name = "Dynamic";
        AssetInfo info = AssetInfo.from(entity);

        JsonNode json = mapper.readTree(mapper.writeValueAsString(info));
        assertEquals("dyn1", json.get("id").asText());
        assertEquals("Dynamic", json.get("name").asText());
        assertEquals(type.name(), json.get("type").asText());
        assertEquals("custom-value", json.at("/settings/customField").asText());
        assertEquals("prof-1", json.get("profile").get("id").asText());
        assertEquals("test-val", json.get("profile").get("param").asText());
        assertEquals("uuid", json.get("uuid").asText());
    }

    private record DynamicProfile(String id, String param) implements AssetProfile {}

    private record DynamicSettings(String customField) implements Settings {}

    @Test
    void serializesUnrecognizedAssetSafely() throws Exception
    {
        String rawJson = "{\"id\":\"unrec-1\",\"environment-id\":\"env\",\"name\":\"Unknown Asset\",\"type\":\"tech.illuin.unknown\",\"custom\":\"value\"}";
        Asset unrecognized = UnrecognizedAsset.of(AssetIdentity.of("unrec-1", "env", "tech.illuin.unknown"), new ObjectMapper().readTree(rawJson));
        AssetEntity entity = new AssetEntity();
        entity.id = "unrec-1";
        entity.environmentId = "env";
        entity.name = "Unknown Asset";
        entity.type = "tech.illuin.unknown";
        entity.properties = unrecognized;
        entity = stamp(entity);

        AssetInfo info = AssetInfo.from(entity);
        assertEquals(unrecognized, info.properties());
        assertEquals("tech.illuin.unknown", info.type());
        assertEquals("tech.illuin.unknown", info.properties().type().name());
        assertEquals(ActivityRegime.UNKNOWN, info.properties().type().regime());
        assertEquals(ServiceFamily.UNKNOWN, info.properties().type().family());
        assertNotNull(info.properties().profile());

        JsonNode json = mapper.readTree(mapper.writeValueAsString(info));
        assertEquals("unrec-1", json.get("id").asText());
        assertEquals("Unknown Asset", json.get("name").asText());
        assertEquals("tech.illuin.unknown", json.get("type").asText());
        assertEquals("uuid", json.get("uuid").asText());
    }

    @Test
    void exposesTheWorkerOwningTheAsset_onlyForAWorkerAsset() throws Exception
    {
        Asset asset = Asset.of(AssetIdentity.of("east.s", "env", LLMStaticModule.TYPE), LLMStaticModule.TYPE, new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), FRANCE, 1000, 500, List.of(new ConstantScenario())), Settings.NONE);
        AssetEntity declared = stamp(AssetEntity.from("env", asset));
        declared.owner = "east";
        AssetEntity local = stamp(AssetEntity.from("env", asset));

        assertEquals("east", mapper.readTree(mapper.writeValueAsString(AssetInfo.from(declared))).get("owner").asText());
        assertFalse(mapper.readTree(mapper.writeValueAsString(AssetInfo.from(local))).has("owner"));
    }

    private static AssetEntity stamp(AssetEntity entity)
    {
        entity.uuid = "uuid";
        entity.createdAt = Instant.ofEpochMilli(1);
        entity.updatedAt = Instant.ofEpochMilli(2);
        return entity;
    }
}
