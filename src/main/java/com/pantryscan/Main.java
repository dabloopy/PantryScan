package com.pantryscan;

import io.javalin.Javalin;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

/*
 *   1. read config from environment variables
 *   2. connect to the database and run migrations
 *   3. start the HTTP server
 * Doing the DB work first means no request can arrive before the schema is ready.
 */
public class Main {

    public static void main(String[] args) {
        int port = Integer.parseInt(env("PORT", "8080"));

        // Variable names match docker-compose.yml on purpose: 
        // one .env file will drive both the container and the app
        DataSource db = Db.connect(
                env("POSTGRES_HOST", "localhost"),
                env("POSTGRES_PORT", "5432"),
                env("POSTGRES_DB", "pantryscan"),
                env("POSTGRES_USER", "pantryscan"),
                env("POSTGRES_PASSWORD", "pantryscan"));
        Db.migrate(db);

        // Javalin 7: every route must be declared inside this config block,
        // before start(). There is no app.get(...) after creation.
        Javalin app = Javalin.create(config -> {

            // Serve files from src/main/resources/public/ at the URL root.
            // index.html -> http://localhost:8080/
            config.staticFiles.add("/public");

            // Health check that proves the DB is reachable, not just the server.
            config.routes.get("/health", ctx -> {
                // try-with-resources: both are closed when the block exits,
                // even if the query throws. Closing a pooled Connection does
                // not close the socket; it returns the connection to Hikari.
                try (Connection conn = db.getConnection();
                     Statement stmt = conn.createStatement()) {
                    stmt.execute("SELECT 1"); // conventional no-op query
                }
                // If getConnection() or execute() throws, the exception escapes
                // the handler and Javalin answers 500 — so a failing /health
                // means "database unreachable".
                ctx.json(new Health("ok")); // Jackson serializes -> {"status":"ok"}
            });
        });

        app.start(port); // binds the port and blocks here until Ctrl-C
    }

    /** Read an environment variable, or the fallback when it isn't set. */
    static String env(String name, String fallback) {
        String value = System.getenv(name); // null when the variable is unset
        return value == null ? fallback : value;
    }

    /**
     * Response body for /health. A record is an immutable data class: Java
     * generates the constructor, accessor, equals, hashCode and toString.
     * Jackson reads the component name "status" to build the JSON key.
     */
    record Health(String status) {}
}