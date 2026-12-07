package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Creates the HikariCP connection pool.
 *
 * <p>Why a pool: opening a PostgreSQL connection costs a TCP handshake, TLS, authentication and
 * a server process fork - tens of milliseconds. A pool opens connections once and lends them
 * out; {@code close()} on a pooled connection returns it to the pool instead of closing it.
 */
public final class HikariPools {

    static final String POOL_NAME = "ppms-pool";

    /** Connections are recycled before this age to dodge firewall/server idle cutoffs. */
    static final long MAX_LIFETIME_MS = 30 * 60 * 1000L;

    private HikariPools() {
        throw new AssertionError("Utility class");
    }

    /** Maps our configuration onto HikariCP's. Separate from {@link #open} so it is unit-testable. */
    static HikariConfig hikariConfig(DatabaseConfig config) {
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName(POOL_NAME);
        hikari.setJdbcUrl(config.url());
        hikari.setUsername(config.username());
        hikari.setPassword(config.password());
        hikari.setMaximumPoolSize(config.maximumPoolSize());
        hikari.setMinimumIdle(config.minimumIdle());
        hikari.setConnectionTimeout(config.connectionTimeout().toMillis());
        hikari.setMaxLifetime(MAX_LIFETIME_MS);
        // > 0: building the pool opens one connection and fails if that is not possible within
        // this time, so a wrong URL or password stops startup instead of failing the first request.
        hikari.setInitializationFailTimeout(config.connectionTimeout().toMillis());
        return hikari;
    }

    /**
     * Opens the pool (connecting immediately, see above).
     *
     * @throws RuntimeException (HikariCP's {@code PoolInitializationException}) if the database
     *         cannot be reached or rejects the credentials
     */
    public static Database open(DatabaseConfig config) {
        HikariDataSource pool = new HikariDataSource(hikariConfig(config));
        return new Database(pool, pool);
    }
}
