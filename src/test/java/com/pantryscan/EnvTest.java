package com.pantryscan;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the .env parser. These need no database and no network,
 * so they run anywhere, including CI.
 */
class EnvTest {

    // JUnit creates a fresh empty directory for each test and deletes it after.
    @TempDir
    Path tempDir;

    @Test
    void parsesKeyValueLinesAndSkipsCommentsAndBlanks() throws IOException {
        Path file = tempDir.resolve(".env");
        Files.writeString(file, """
                # a comment
                POSTGRES_PORT=5433

                PORT = 9090
                """);

        Map<String, String> values = Env.loadDotenv(file);

        assertEquals("5433", values.get("POSTGRES_PORT"));
        assertEquals("9090", values.get("PORT"));   // whitespace around '=' is stripped
        assertEquals(2, values.size());              // comment and blank line ignored
    }

    @Test
    void splitsOnFirstEqualsOnlySoValuesMayContainEquals() throws IOException {
        Path file = tempDir.resolve(".env");
        Files.writeString(file, "DB_URL=jdbc:postgresql://localhost/db?ssl=true\n");

        Map<String, String> values = Env.loadDotenv(file);

        assertEquals("jdbc:postgresql://localhost/db?ssl=true", values.get("DB_URL"));
    }

    @Test
    void missingFileYieldsEmptyMapSoDotenvIsOptional() {
        Map<String, String> values = Env.loadDotenv(tempDir.resolve("does-not-exist"));

        assertTrue(values.isEmpty());
    }

    @Test
    void lineWithoutEqualsIsIgnored() throws IOException {
        Path file = tempDir.resolve(".env");
        Files.writeString(file, "just some junk\nKEY=value\n");

        Map<String, String> values = Env.loadDotenv(file);

        assertFalse(values.containsKey("just some junk"));
        assertEquals("value", values.get("KEY"));
    }
}