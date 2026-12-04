package tech.illuin.wombat.engine.module.settings;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.connector.ConnectorClientMocks;
import tech.illuin.wombat.module.boavizta.BoaviztaSettings;
import tech.illuin.wombat.module.ecologits.EcologitsSettings;
import tech.illuin.wombat.module.huggingface.HuggingFaceSettings;
import tech.illuin.wombat.module.llm_openrouter.LLMOpenRouterSettings;
import tech.illuin.wombat.module.models_dev.ModelsDevSettings;
import tech.illuin.wombat.module.openmodels.OpenModelsSettings;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The other tests run the Boavizta and Ecologits modules on mocked clients ({@link ConnectorClientMocks}), and the
 * OpenRouter and referential ones on unreachable APIs: this one checks that {@code wombat.module.settings} reaches their settings,
 * without which they would quietly fall back to the public APIs.
 */
@QuarkusTest
class ModuleSettingsConfigTest
{
    @Inject
    ModuleSettingsReader reader;

    @Test
    void moduleSettingsReachTheirModules()
    {
        assertEquals(
            Set.of(
                new BoaviztaSettings("http://localhost:0/boavizta/v1/", "http://proxy.example.com:3128"),
                new EcologitsSettings("http://localhost:0/ecologits/", null),
                new LLMOpenRouterSettings("http://localhost:0/openrouter", null),
                new ModelsDevSettings("http://localhost:0/models-dev/", null),
                new OpenModelsSettings("http://localhost:0/openmodels/", null),
                new HuggingFaceSettings("http://localhost:0/huggingface/", null, null)
            ),
            Set.copyOf(this.reader.read())
        );
    }
}
