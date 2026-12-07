package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;
import com.petrolpump.exception.DatabaseStartupException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Production {@link DatabaseFactory}: open the HikariCP pool, then apply Flyway migrations.
 *
 * <p>Fail fast and clean up: an unreachable database or a failing migration stops startup with
 * an actionable message, and a pool opened before a migration failure is closed before the
 * exception propagates.
 *
 * <p>The two steps are injected as functions so this sequencing logic is unit-tested without a
 * database; production uses {@link HikariPools#open} and {@link FlywayMigrator#migrate}.
 */
public final class PostgresDatabaseFactory implements DatabaseFactory {

    private static final Logger log = LoggerFactory.getLogger(PostgresDatabaseFactory.class);

    private final Function<DatabaseConfig, Database> poolOpener;
    private final ToIntFunction<DataSource> migrator;

    public PostgresDatabaseFactory() {
        this(HikariPools::open, FlywayMigrator::migrate);
    }

    PostgresDatabaseFactory(Function<DatabaseConfig, Database> poolOpener, ToIntFunction<DataSource> migrator) {
        this.poolOpener = Objects.requireNonNull(poolOpener, "poolOpener");
        this.migrator = Objects.requireNonNull(migrator, "migrator");
    }

    @Override
    public Database open(DatabaseConfig config) {
        Database database;
        try {
            database = poolOpener.apply(config);
        } catch (RuntimeException e) {
            throw new DatabaseStartupException("Cannot connect to the database at " + config.url()
                    + " as user '" + config.username() + "'. Is PostgreSQL running (docker compose up -d)"
                    + " and is PPMS_DB_PASSWORD correct? Cause: " + e.getMessage(), e);
        }
        log.info("Connected to {} (pool max {} connections)", config.url(), config.maximumPoolSize());

        if (config.migrateOnStartup()) {
            try {
                int applied = migrator.applyAsInt(database.dataSource());
                log.info("Database schema is up to date ({} migration(s) applied now)", applied);
            } catch (RuntimeException e) {
                closeAfterFailure(database, e);
                throw new DatabaseStartupException("Database migration failed: " + e.getMessage(), e);
            }
        } else {
            log.warn("db.migrate-on-startup=false: the schema is not checked or migrated");
        }
        return database;
    }

    /** Closes the pool; a failure to close is kept as a suppressed exception, not lost. */
    private static void closeAfterFailure(Database database, RuntimeException failure) {
        try {
            database.close();
        } catch (RuntimeException closeFailure) {
            failure.addSuppressed(closeFailure);
        }
    }
}
