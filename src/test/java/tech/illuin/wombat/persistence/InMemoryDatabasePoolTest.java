package tech.illuin.wombat.persistence;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class InMemoryDatabasePoolTest
{
    @Test
    void anInMemoryDatabaseIsServedThroughASingleConnection()
    {
        Map<String, String> properties = new HashMap<>(Map.of(PersistenceBackendConfigSourceFactory.SQLITE_JDBC_URL_KEY, "jdbc:sqlite::memory:"));

        PersistenceBackendConfigSourceFactory.pinInMemoryDatabase(properties);

        assertEquals("1", properties.get("quarkus.datasource.sqlite.jdbc.min-size"));
        assertEquals("1", properties.get("quarkus.datasource.sqlite.jdbc.max-size"));
    }

    @Test
    void aDatabaseFileKeepsItsPool()
    {
        Map<String, String> properties = new HashMap<>(Map.of(PersistenceBackendConfigSourceFactory.SQLITE_JDBC_URL_KEY, "jdbc:sqlite:./data/db/local.db"));

        PersistenceBackendConfigSourceFactory.pinInMemoryDatabase(properties);

        assertFalse(properties.containsKey("quarkus.datasource.sqlite.jdbc.max-size"));
    }
}
