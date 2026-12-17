package tech.illuin.wombat.engine.monitor;

import tools.jackson.dataformat.yaml.YAMLMapper;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tech.illuin.wombat.engine.module.settings.SettingsDefaults;
import tech.illuin.wombat.engine.module.WombatModuleConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The environments file is an optional way to provision environments: the app must start without it.
 */
class MonitorConfigTest
{
    @TempDir
    Path directory;

    @Test
    void aMissingFileProvisionsNothing()
    {
        MonitoredEnvironments environments = load(this.directory.resolve("monitored-environments.yaml").toString());

        assertTrue(environments.environments().isEmpty());
    }

    @Test
    void aDirectoryProvisionsNothing() throws IOException
    {
        /* What Docker bind-mounts when the host file is missing */
        Path mounted = Files.createDirectory(this.directory.resolve("monitored-environments.yaml"));

        MonitoredEnvironments environments = load(mounted.toString());

        assertTrue(environments.environments().isEmpty());
    }

    @Test
    void anEmptyEnvironmentsKeyProvisionsNothing() throws IOException
    {
        Path file = Files.writeString(this.directory.resolve("monitored-environments.yaml"), "environments:\n");

        MonitoredEnvironments environments = load(file.toString());

        assertEquals(List.of(), environments.allAssets());
    }

    @Test
    void anEnvironmentNamesItsWorkspace_bySlug() throws IOException
    {
        Path file = Files.writeString(this.directory.resolve("monitored-environments.yaml"), "environments:\n  prod:\n    id: Production\n    workspace: team-a\n    assets: []\n");

        assertEquals("team-a", load(file.toString()).environments().get("prod").workspace());

        Files.writeString(file, "environments:\n  prod:\n    id: Production\n    workspace: Team A\n    assets: []\n");
        assertThrows(ConstraintViolationException.class, () -> load(file.toString()));
    }

    private static MonitoredEnvironments load(String location)
    {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        YAMLMapper mapper = new WombatModuleConfig().provideYAMLMapper(List.of());
        return MonitorConfig.load(location, mapper, validator, SettingsDefaults.NONE);
    }
}
