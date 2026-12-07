/**
 * Database infrastructure: opening the connection pool, running Flyway migrations and the
 * handle the application context owns and closes. Repositories (JDBC, Phase 6B) only ever see
 * a {@link javax.sql.DataSource}.
 *
 * <p>Introduced in: Phase 6A.
 */
package com.petrolpump.database;
