package tech.illuin.wombat.persistence;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * A database file, new on each run: one left by a former run would fail the validation of the migrations edited since.
 */
public class SQLiteFileProfile implements QuarkusTestProfile
{
    @Override
    public Map<String, String> getConfigOverrides()
    {
        try {
            Path directory = Files.createTempDirectory(Path.of("target"), "sqlite-file-");
            return Map.of(
                "persistence.backend.mode", "sqlite",
                "persistence.backend.sqlite.jdbc-url", "jdbc:sqlite:" + directory.resolve("wombat.db")
            );
        }
        catch (IOException e) {
            throw new UncheckedIOException("Could not create a directory for the database file", e);
        }
    }
}
