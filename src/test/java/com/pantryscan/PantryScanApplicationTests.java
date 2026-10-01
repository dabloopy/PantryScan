package com.pantryscan;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Boots the full application against a real PostgreSQL.
 *
 * Testcontainers starts a postgres:16-alpine container before the test and
 * removes it after, so this needs Docker running — the same requirement as
 * `docker compose up`. GitHub's ubuntu runners have Docker, so CI runs it too.
 *
 * Passing means: the context wired every bean, Flyway migrated an empty DB
 * from scratch, and Hibernate validated the (currently empty) entity set
 * against it. When #8 adds entities and migrations, this test is what catches
 * a column-name mismatch between the two.
 */
@SpringBootTest
@Testcontainers
class PantryScanApplicationTests {

    // static: one container shared by all tests in this class, not one per test.
    // @ServiceConnection: Boot reads the container's random port, user, and
    // password and overrides spring.datasource.* with them — so the test never
    // touches your real docker-compose database.
    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void contextLoads() {
        // No assertions needed: if startup throws, the test fails.
    }
}