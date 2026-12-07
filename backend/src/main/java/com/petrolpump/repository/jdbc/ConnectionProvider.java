package com.petrolpump.repository.jdbc;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Where {@link JdbcTemplate} gets its connections, and how it gives them back.
 *
 * <p>Outside a transaction a connection is borrowed from the pool for one statement and returned
 * right after. Inside a transaction (Phase 6C) every statement on the thread must use the
 * <em>same</em> connection - commit and rollback are per connection - and "release" must not
 * return it early. Hiding both behind this interface lets {@code JdbcTemplate} stay unaware of
 * transactions.
 */
public interface ConnectionProvider {

    Connection acquire() throws SQLException;

    void release(Connection connection) throws SQLException;
}
