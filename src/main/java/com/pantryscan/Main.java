package com.pantryscan;

import io.javalin.Javalin;

public class Main {

    public static void main(String[] args) {
        int port = Integer.parseInt(env("PORT", "8080"));

        Javalin app = Javalin.create(config -> {
            config.staticFiles.add("/public");
            config.routes.get("/health", ctx -> ctx.json(new Health("ok")));
        });

        app.start(port);
    }

    /** Read an environment variable, falling back to a default when unset. */
    static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null ? fallback : value;
    }

    /** Response body for /health. A record is an immutable class with a constructor, getters, equals and toString generated. */
    record Health(String status) {}
}