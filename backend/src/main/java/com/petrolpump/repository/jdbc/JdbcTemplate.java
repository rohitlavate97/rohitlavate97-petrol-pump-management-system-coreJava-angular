package com.petrolpump.repository.jdbc;

import com.petrolpump.exception.DataAccessException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Small helper that removes JDBC boilerplate from repositories while keeping SQL explicit.
 *
 * <p>Every method follows the same discipline, implemented once in {@link #execute}:
 * acquire a connection, prepare the statement, bind parameters ({@link SqlParameters}), run,
 * close the {@code ResultSet} and {@code PreparedStatement} (try-with-resources), release the
 * connection (even on failure), and translate {@code SQLException} into the unchecked
 * {@link DataAccessException} hierarchy ({@link SqlExceptionTranslator}).
 *
 * <p>Stateless apart from its {@link ConnectionProvider}, so one instance is shared by all
 * repositories and threads.
 */
public final class JdbcTemplate {

    private static final int SQL_SUMMARY_LENGTH = 120;

    private final ConnectionProvider connections;

    public JdbcTemplate(ConnectionProvider connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    /** What a statement does once prepared and bound. */
    @FunctionalInterface
    private interface StatementWork<R> {
        R run(PreparedStatement statement) throws SQLException;
    }

    /** Creates the statement on a connection (plain, or with generated-key retrieval). */
    @FunctionalInterface
    private interface StatementFactory {
        PreparedStatement prepare(Connection connection) throws SQLException;
    }

    /** All rows, mapped in order. */
    public <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) {
        Objects.requireNonNull(mapper, "mapper");
        return execute(sql, connection -> connection.prepareStatement(sql), params, statement -> {
            try (ResultSet rows = statement.executeQuery()) {
                List<T> result = new ArrayList<>();
                int rowNumber = 0;
                while (rows.next()) {
                    result.add(mapper.mapRow(rows, rowNumber++));
                }
                return result;
            }
        });
    }

    /**
     * Zero or one row - for lookups by id or unique key.
     *
     * @throws DataAccessException if more than one row matches (the query isn't unique)
     */
    public <T> Optional<T> queryForOptional(String sql, RowMapper<T> mapper, Object... params) {
        List<T> rows = query(sql, mapper, params);
        if (rows.size() > 1) {
            throw new DataAccessException("Expected at most one row but got " + rows.size() + " for: " + summarize(sql), null);
        }
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /**
     * Exactly one row.
     *
     * @throws DataAccessException if no row or several rows match
     */
    public <T> T queryForObject(String sql, RowMapper<T> mapper, Object... params) {
        return queryForOptional(sql, mapper, params).orElseThrow(() ->
                new DataAccessException("Expected exactly one row but got none for: " + summarize(sql), null));
    }

    /** A single numeric value, typically {@code SELECT count(*) ...}. */
    public long queryForLong(String sql, Object... params) {
        return queryForObject(sql, (rows, rowNumber) -> rows.getLong(1), params);
    }

    /** INSERT/UPDATE/DELETE. @return number of affected rows */
    public int update(String sql, Object... params) {
        return execute(sql, connection -> connection.prepareStatement(sql), params, PreparedStatement::executeUpdate);
    }

    /**
     * INSERT returning the generated {@code id}. Asking for the {@code id} column by name makes the
     * PostgreSQL driver append {@code RETURNING id}; reading it back needs no second query and no
     * race with other inserts.
     */
    public long insertAndReturnId(String sql, Object... params) {
        return execute(sql, connection -> connection.prepareStatement(sql, new String[] {"id"}), params, statement -> {
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("INSERT returned no generated id");
                }
                return keys.getLong(1);
            }
        });
    }

    /**
     * The same statement with many parameter sets, sent to the database as one batch (one network
     * round trip instead of one per row).
     *
     * @return affected rows per parameter set
     */
    public int[] batchUpdate(String sql, List<Object[]> parameterSets) {
        Objects.requireNonNull(parameterSets, "parameterSets");
        if (parameterSets.isEmpty()) {
            return new int[0];
        }
        return execute(sql, connection -> connection.prepareStatement(sql), new Object[0], statement -> {
            for (Object[] params : parameterSets) {
                SqlParameters.bind(statement, params);
                statement.addBatch();
            }
            return statement.executeBatch();
        });
    }

    private <R> R execute(String sql, StatementFactory factory, Object[] params, StatementWork<R> work) {
        Objects.requireNonNull(sql, "sql");
        Connection connection;
        try {
            connection = connections.acquire();
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("Acquiring a connection for: " + summarize(sql), e);
        }

        RuntimeException failure = null;
        try (PreparedStatement statement = factory.prepare(connection)) {
            SqlParameters.bind(statement, params);
            return work.run(statement);
        } catch (SQLException e) {
            failure = SqlExceptionTranslator.translate(summarize(sql), e);
            throw failure;
        } catch (RuntimeException e) {
            failure = e;
            throw e;
        } finally {
            release(connection, sql, failure);
        }
    }

    /**
     * Always releases. A release failure after a successful statement is reported; after a failed
     * one it is attached as suppressed, so the original error is not hidden.
     */
    private void release(Connection connection, String sql, RuntimeException failure) {
        try {
            connections.release(connection);
        } catch (SQLException e) {
            DataAccessException releaseFailure = SqlExceptionTranslator.translate("Releasing the connection for: " + summarize(sql), e);
            if (failure != null) {
                failure.addSuppressed(releaseFailure);
            } else {
                throw releaseFailure;
            }
        }
    }

    /** One line, bounded: SQL text carries no values (they are bound), so it is safe to log. */
    static String summarize(String sql) {
        String oneLine = sql.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= SQL_SUMMARY_LENGTH ? oneLine : oneLine.substring(0, SQL_SUMMARY_LENGTH) + "...";
    }
}
