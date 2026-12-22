package tech.illuin.wombat.endpoint;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * A worker given a secret store, which it does not serve. Shared, as each profile is an app of its own in the tests' JVM.
 */
public class WorkerProfile implements QuarkusTestProfile
{
    @Override
    public Map<String, String> getConfigOverrides()
    {
        String kek = Base64.getEncoder().encodeToString("01234567890123456789012345678901".getBytes(StandardCharsets.UTF_8));
        return Map.of(
            "wombat.mode", "worker",
            "wombat.worker.id", "test-worker",
            "wombat.worker.aggregator.url", "http://localhost:0",
            "wombat.worker.aggregator.api-key", "unused",
            "wombat.secret.write-mode", "DATABASE",
            "wombat.secret.database.active-kek-id", "test",
            "wombat.secret.database.kek.test", kek
        );
    }
}
