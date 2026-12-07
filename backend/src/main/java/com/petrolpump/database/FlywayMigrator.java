package com.petrolpump.database;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

import javax.sql.DataSource;

/**
 * Applies the versioned SQL migrations in {@code src/main/resources/db/migration}.
 *
 * <p>Flyway records every applied migration (version, checksum) in the
 * {@code flyway_schema_history} table, applies only new ones, in version order, each in its own
 * transaction - PostgreSQL supports transactional DDL, so a failing migration leaves no
 * half-applied schema behind.
 */
public final class FlywayMigrator {

    static final String LOCATION = "classpath:db/migration";

    private FlywayMigrator() {
        throw new AssertionError("Utility class");
    }

    /**
     * @return number of migrations applied by this call (0 when the schema is current)
     * @throws org.flywaydb.core.api.FlywayException if a migration fails or an applied
     *         migration file was modified
     */
    public static int migrate(DataSource dataSource) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations(LOCATION)
                .failOnMissingLocations(true)
                .validateMigrationNaming(true)
                // "clean" drops every object in the schema; it must never be reachable in this app.
                .cleanDisabled(true)
                .load();
        MigrateResult result = flyway.migrate();
        return result.migrationsExecuted;
    }
}
