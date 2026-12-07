/**
 * Plain-JDBC building blocks used by every repository: row mapping, parameter binding,
 * connection acquisition, the {@link com.petrolpump.repository.jdbc.JdbcTemplate} helper and
 * SQL error translation. All SQL values travel as {@code PreparedStatement} parameters.
 *
 * <p>Introduced in: Phase 6B (transactions and paging: 6C).
 */
package com.petrolpump.repository.jdbc;
