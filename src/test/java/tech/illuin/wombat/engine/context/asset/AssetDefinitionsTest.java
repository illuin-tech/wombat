package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.jsontype.NamedType;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.activity.commons.Country;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.configuration.AssetConfiguration;
import tech.illuin.wombat.core.asset.profile.AssetProfile;
import tech.illuin.wombat.core.asset.profile.Lifetime;
import tech.illuin.wombat.core.asset.term.CloudInstanceId;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.asset.term.ServerProviderId;
import tech.illuin.wombat.core.asset.type.ActivityRegime;
import tech.illuin.wombat.core.asset.type.AssetType;
import tech.illuin.wombat.core.asset.type.ServiceFamily;
import tech.illuin.wombat.core.secret.SecretKey;
import tech.illuin.wombat.core.source.Period;
import tech.illuin.wombat.engine.context.asset.AssetDefinitions.Parts;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIAsset;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPICloudProfile;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.llm_static.LLMStaticAsset;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIAsset;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIProfile;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssetDefinitionsTest
{
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new LLMStaticModule(), new LLMVertexAIModule(), new KubernetesAPIModule()));
    private static final AssetDefinitions DEFINITIONS = new AssetDefinitions(MAPPER);

    @Test
    void anAssetWithoutConfigurationIsItsBaseAndItsProfile() throws Exception
    {
        LLMStaticAsset asset = new LLMStaticAsset(
            AssetIdentity.of("llm", "e1", LLMStaticModule.TYPE),
            new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("m"), Country.FRANCE, 1000, 500, List.of(new ConstantScenario()))
        );

        Parts parts = DEFINITIONS.split(asset);

        assertFalse(MAPPER.readTree(parts.base()).has("profile"));
        assertEquals(MAPPER.readTree(MAPPER.writeValueAsString(asset.profile())), MAPPER.readTree(parts.profile()));
        assertNull(parts.configuration());
        assertEquals(asset, DEFINITIONS.assemble(parts.base(), parts.profile(), parts.configuration()));
    }

    @Test
    void theConfigurationIsTheFieldsItIsDerivedFrom() throws Exception
    {
        LLMVertexAIAsset asset = new LLMVertexAIAsset(
            AssetIdentity.of("vertex", "e1", LLMVertexAIModule.TYPE), "https://monitoring.googleapis.com", "projects/p1", null, new LLMVertexAIProfile(500, List.of("gemini"))
        );

        Parts parts = DEFINITIONS.split(asset);

        JsonNode base = MAPPER.readTree(parts.base());
        assertFalse(base.has("resourceName") || base.has("profile"));
        assertTrue(base.has("googleUrl"));
        assertEquals(MAPPER.readTree("{\"resourceName\":\"projects/p1\"}"), MAPPER.readTree(parts.configuration()));
        assertEquals(asset, DEFINITIONS.assemble(parts.base(), parts.profile(), parts.configuration()));
    }

    @Test
    void aClustersConfigurationIsItsNamespaces() throws Exception
    {
        KubernetesAPIAsset asset = new KubernetesAPIAsset(
            AssetIdentity.of("cluster", "e1", KubernetesAPIModule.TYPE), new SecretKey("kubeconfig"), Set.of("a", "b"), Optional.empty(), Optional.empty(), Period.ZERO,
            new KubernetesAPICloudProfile(ServerProviderId.of("aws"), CloudInstanceId.of("c5.large"), Country.FRANCE, Lifetime.ofYears(5))
        );

        Parts parts = DEFINITIONS.split(asset);

        assertFalse(MAPPER.readTree(parts.base()).has("namespaces"));
        assertTrue(MAPPER.readTree(parts.configuration()).has("namespaces"));
        assertEquals(asset, DEFINITIONS.assemble(parts.base(), parts.profile(), parts.configuration()));
    }

    @Test
    void anUnrecognizedAssetIsSplitOnItsProfileOnly() throws Exception
    {
        UnrecognizedAsset asset = new UnrecognizedAsset(
            AssetIdentity.of("x", "e1", "acme.unknown"), "{\"id\":\"x\",\"environmentId\":\"e1\",\"type\":\"acme.unknown\",\"scope\":\"s\",\"profile\":{\"size\":1}}"
        );

        Parts parts = DEFINITIONS.split(asset);

        assertTrue(MAPPER.readTree(parts.base()).has("scope"));
        assertEquals(MAPPER.readTree("{\"size\":1}"), MAPPER.readTree(parts.profile()));
        assertNull(parts.configuration());
        UnrecognizedAsset assembled = assertInstanceOf(UnrecognizedAsset.class, DEFINITIONS.assemble(parts.base(), parts.profile(), null));
        assertEquals(MAPPER.readTree(asset.rawJson()), MAPPER.readTree(assembled.rawJson()));
    }

    @Test
    void configurationOf_tellsTheConfigurationABaseStillHolds() throws Exception
    {
        LLMVertexAIAsset asset = new LLMVertexAIAsset(
            AssetIdentity.of("vertex", "e1", LLMVertexAIModule.TYPE), "https://monitoring.googleapis.com", "projects/p1", null, new LLMVertexAIProfile(500, List.of("gemini"))
        );
        Parts parts = DEFINITIONS.split(asset);
        /* As stored before configurations were: the whole definition, but its profile */
        ObjectNode whole = (ObjectNode) MAPPER.readTree(parts.base());
        whole.put("resourceName", "projects/p1");

        assertEquals(MAPPER.readTree(parts.configuration()), MAPPER.readTree(DEFINITIONS.configurationOf(whole.toString())));
        assertNull(DEFINITIONS.configurationOf(parts.base()));
    }

    @Test
    void aConfigurationNotNamedAfterItsFieldsCannotBeStored()
    {
        JsonMapper mapper = MAPPER.copy();
        mapper.registerSubtypes(new NamedType(OddAsset.class, OddAsset.TYPE.name()));
        OddAsset asset = new OddAsset(AssetIdentity.of("odd", "e1", OddAsset.TYPE), "scope", new OddProfile(1));

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> new AssetDefinitions(mapper).split(asset));

        assertTrue(error.getMessage().contains("must name its properties after the asset fields"), error.getMessage());
    }

    /** Its configuration names the field it is derived from otherwise. */
    record OddAsset(@JsonUnwrapped AssetIdentity identity, String scope, OddProfile profile) implements Asset
    {
        static final AssetType TYPE = AssetType.of("acme", "test", "odd", ActivityRegime.MODELED, ServiceFamily.LLM);

        @Override
        @JsonIgnore
        public AssetType type()
        {
            return TYPE;
        }

        @Override
        public OddConfiguration configuration()
        {
            return new OddConfiguration(this.scope);
        }
    }

    record OddProfile(int size) implements AssetProfile {}

    record OddConfiguration(String query) implements AssetConfiguration {}
}
