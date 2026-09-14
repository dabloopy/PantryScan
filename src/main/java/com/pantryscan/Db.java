package com.pantryscan;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;

import javax.sql.DataSource;


//building the connection pool and applying schema migrations.
public class Db {

    /*
     * Build a pooled connection to PostgreSQL.
     * Returns the DataSource interface so the caller can borrow connections from the pool.
     */
    public static DataSource connect(String host, String port, String name, String user, String password) {
        HikariConfig config = new HikariConfig();

        // JDBC URL format: jdbc:postgresql://host:port/database
        // The "jdbc:postgresql" prefix is what makes the JVM pick the Postgres
        // driver from the classpath. We never import the driver directly.
        config.setJdbcUrl("jdbc:postgresql://" + host + ":" + port + "/" + name);
        config.setUsername(user);
        config.setPassword(password);

        // Max real connections Hikari keeps open to Postgres. 
        // Postgres itself defaults to a cap of 100. (5 for now)
        config.setMaximumPoolSize(5);

        // Opens the connections now, so that any problems 
        // with the URL or password are detected at startup
        return new HikariDataSource(config);
    }

    /**
     * Run any SQL migration files that haven't been applied yet.
     *
     * Flyway scans classpath:db/migration (src/main/resources/db/migration)
     * for files named V<number>__<description>.sql, compares them to its own
     * flyway_schema_history table, runs the new ones in version order
     * if no files present it creates history table 
     */
    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource) // borrow connections from our pool
                .load()                 // build the Flyway instance
                .migrate();             // apply pending migrations
    }
}