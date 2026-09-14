package com.pantryscan;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Configuration lookup with three sources, checked in order:
 *   1. a real environment variable (export FOO=bar, or CI secrets)
 *   2. a line in the .env file in the working directory
 *   3. the fallback the caller passes
 * The .env file uses the same KEY=VALUE format Docker Compose reads, so
 * one file configures both the database container and this app.
 */
public class Env {

    // Loaded once when the class is first used. Never modified after that.
    private static final Map<String, String> DOTENV = loadDotenv(Path.of(".env"));

    /** Value for {@code name}, or {@code fallback} if it is set nowhere. */
    public static String get(String name, String fallback) {
        String fromShell = System.getenv(name);
        if (fromShell != null) {
            return fromShell; // real env vars win, so CI and one-off overrides work
        }
        return DOTENV.getOrDefault(name, fallback);
    }

    /**
     * Parse a .env file into a map. Missing file -> empty map, which makes the
     * file optional: a fresh clone runs on defaults with no setup.
     */
    private static Map<String, String> loadDotenv(Path file) {
        Map<String, String> values = new HashMap<>();
        if (!Files.exists(file)) {
            return values;
        }
        try {
            for (String rawLine : Files.readAllLines(file)) {
                String line = rawLine.strip();

                // Skip blank lines and comments
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }

                // Split on the FIRST '=' only, so values may contain '='
                int eq = line.indexOf('=');
                if (eq < 0) {
                    continue; // not KEY=VALUE, ignore
                }
                String key = line.substring(0, eq).strip();
                String value = line.substring(eq + 1).strip();
                values.put(key, value);
            }
        } catch (IOException e) {
            // A .env that exists but can't be read is a setup problem — fail fast.
            throw new RuntimeException("Could not read " + file.toAbsolutePath(), e);
        }
        return values;
    }
}