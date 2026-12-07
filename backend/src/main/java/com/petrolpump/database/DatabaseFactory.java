package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;

/**
 * Opens the application's database. The composition root depends on this interface, so tests
 * can supply a database without PostgreSQL (dependency inversion).
 */
@FunctionalInterface
public interface DatabaseFactory {

    /** @throws com.petrolpump.exception.DatabaseStartupException if the database cannot be used */
    Database open(DatabaseConfig config);
}
