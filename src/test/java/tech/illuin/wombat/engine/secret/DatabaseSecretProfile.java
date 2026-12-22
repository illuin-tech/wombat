package tech.illuin.wombat.engine.secret;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Secrets written to the database, without authentication.
 */
public class DatabaseSecretProfile implements QuarkusTestProfile
{
    @Override
    public Map<String, String> getConfigOverrides()
    {
        String kek = Base64.getEncoder().encodeToString("01234567890123456789012345678901".getBytes(StandardCharsets.UTF_8));
        return Map.of(
            "wombat.secret.write-mode", "DATABASE",
            "wombat.secret.database.active-kek-id", "test",
            "wombat.secret.database.kek.test", kek
        );
    }
}
