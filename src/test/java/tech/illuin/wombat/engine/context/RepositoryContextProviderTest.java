package tech.illuin.wombat.engine.context;

import tools.jackson.databind.ObjectMapper;
import tech.illuin.wombat.core.module.Settings;
import tech.illuin.wombat.core.asset.Asset;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.engine.context.asset.model.UnrecognizedAsset;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.context.asset.persistence.AssetRepository;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentEntity;
import tech.illuin.wombat.engine.context.environment.persistence.EnvironmentRepository;
import tech.illuin.wombat.module.llm_static.LLMStaticModule;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.core.asset.Environment;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.context.WombatContext;

import tech.illuin.wombat.module.llm_static.LLMStaticProfile;
import tech.illuin.wombat.module.llm_static.scenario.ConstantScenario;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static tech.illuin.wombat.core.activity.commons.Country.FRANCE;

class RepositoryContextProviderTest
{
    private final EnvironmentRepository environmentRepository = mock(EnvironmentRepository.class);
    private final AssetRepository assetRepository = mock(AssetRepository.class);

    @Test
    void provide_filtersOutUnrecognizedAssetsFromActiveContext()
    {
        EnvironmentEntity envEntity = new EnvironmentEntity();
        envEntity.id = "env-1";
        envEntity.name = "Environment 1";

        when(this.environmentRepository.findActive()).thenReturn(List.of(envEntity));

        Asset validAsset = Asset.of(AssetIdentity.of("valid-1", "env-1", LLMStaticModule.TYPE), LLMStaticModule.TYPE, new LLMStaticProfile(ModelProviderId.of("mistralai"), ModelId.of("mistral-tiny"), FRANCE, 200, 100, List.of(
                new ConstantScenario()
            )), Settings.NONE);
        AssetEntity validEntity = AssetEntity.from("env-1", validAsset);

        Asset unrecognizedAsset = UnrecognizedAsset.of(AssetIdentity.of("unrec-1", "env-1", "tech.illuin.dropped.Asset"), new ObjectMapper().readTree("{\"id\":\"unrec-1\"}"));
        AssetEntity unrecognizedEntity = new AssetEntity();
        unrecognizedEntity.id = "unrec-1";
        unrecognizedEntity.environmentId = "env-1";
        unrecognizedEntity.name = "Dropped Module Asset";
        unrecognizedEntity.type = "tech.illuin.dropped.Asset";
        unrecognizedEntity.properties = unrecognizedAsset;

        when(this.assetRepository.findByEnvironment("env-1")).thenReturn(List.of(validEntity, unrecognizedEntity));

        RepositoryContextProvider provider = new RepositoryContextProvider(this.environmentRepository, this.assetRepository);
        WombatContext context = provider.provide();

        List<Environment> environments = context.environments();
        assertEquals(1, environments.size());
        Environment env = environments.getFirst();
        assertEquals("env-1", env.id());
        assertEquals(1, env.assets().size());
        assertEquals(validAsset, env.assets().getFirst());
    }
}
