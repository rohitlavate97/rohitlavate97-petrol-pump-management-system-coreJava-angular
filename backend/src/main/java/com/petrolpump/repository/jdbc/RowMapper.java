package com.petrolpump.repository.jdbc;

import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Maps the current row of a {@link ResultSet} to an object. The caller has already positioned
 * the cursor (called {@code next()}); a mapper must not move it.
 *
 * <pre>{@code
 * RowMapper<FuelCategory> MAPPER = (rs, row) -> new FuelCategory(
 *         rs.getLong("id"), rs.getString("name"), rs.getBigDecimal("price_per_litre"));
 * }</pre>
 *
 * @param <T> mapped type
 */
@FunctionalInterface
public interface RowMapper<T> {

    /**
     * @param rowNumber zero-based index of the row within the result
     */
    T mapRow(ResultSet resultSet, int rowNumber) throws SQLException;
}
