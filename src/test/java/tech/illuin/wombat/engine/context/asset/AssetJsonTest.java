package tech.illuin.wombat.engine.context.asset;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.Asset;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPIModule;
import tech.illuin.wombat.module.kubernetes_api.KubernetesAPISettings;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssetJsonTest
{
    private static final WombatModuleConfig CONFIG = new WombatModuleConfig();
    private static final JsonMapper JSON = CONFIG.provideJsonMapper(List.of(new KubernetesAPIModule()));
    private static final YAMLMapper YAML = CONFIG.provideYAMLMapper(List.of(new KubernetesAPIModule()));

    @Test
    void readsTheSettingsFromTheirBlock_andIgnoresOtherUnknownKeys()
    {
        Asset asset = JSON.readValue("""
            {"id": "c", "environmentId": "e", "type": "tech.illuin.wombat-module.kubernetes-api", "name": "Served back",
             "profile": {"type": "inferred"}, "settings": {"namespaces": ["ns"], "auth": {"type": "kubeconfig", "key": "k"}}}
            """, Asset.class);

        assertEquals(Set.of("ns"), ((KubernetesAPISettings) asset.settings()).namespaces());
    }

    @Test
    void rejectsASettingOutOfItsBlock_inJsonAndInYaml()
    {
        DatabindException json = assertThrows(DatabindException.class, () -> JSON.readValue("""
            {"id": "c", "environmentId": "e", "type": "tech.illuin.wombat-module.kubernetes-api", "profile": {"type": "inferred"},
             "readTimeout": "PT5S", "settings": {"namespaces": ["ns"], "auth": {"type": "kubeconfig", "key": "k"}}}
            """, Asset.class));
        DatabindException yaml = assertThrows(DatabindException.class, () -> YAML.readValue("""
            id: c
            environment-id: e
            type: tech.illuin.wombat-module.kubernetes-api
            profile:
              type: inferred
            read-timeout: PT5S
            """, Asset.class));

        assertTrue(json.getMessage().contains("Property 'readTimeout' of asset c is a setting"), json.getMessage());
        assertTrue(yaml.getMessage().contains("Property 'read-timeout' of asset c is a setting"), yaml.getMessage());
    }

    @Test
    void keepsAnAssetOfAMissingModuleWhole()
    {
        Asset asset = JSON.readValue("""
            {"id": "c", "environmentId": "e", "type": "acme.gone", "endpoint": "http://gone"}
            """, Asset.class);

        assertTrue(UnrecognizedAsset.is(asset));
        assertEquals("http://gone", UnrecognizedAsset.definition(asset).orElseThrow().get("endpoint").asString());
    }
}
