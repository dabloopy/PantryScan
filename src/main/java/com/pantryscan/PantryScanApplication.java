package com.pantryscan;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point. This one annotation does three things:
 *   - @Configuration: this class can define beans (we don't yet)
 *   - @EnableAutoConfiguration: look at the classpath and configure what's
 *     there — Tomcat because starter-web is present, a HikariCP pool and
 *     Flyway because a DataSource and flyway-core are present, and so on.
 *     This replaces the Db.java and Env.java we wrote by hand.
 *   - @ComponentScan: find every @Component/@Service/@Repository/@Controller
 *     in com.pantryscan and below, and wire them together.
 *
 * Startup order is the same as before, just automated:
 * config → DataSource → Flyway migrate → Hibernate validate → Tomcat listens.
 */
@SpringBootApplication
public class PantryScanApplication {

    public static void main(String[] args) {
        SpringApplication.run(PantryScanApplication.class, args);
    }
}