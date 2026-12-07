package com.petrolpump.repository.sale;

import com.petrolpump.entity.Customer;
import com.petrolpump.entity.CustomerRestorer;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;

/** JDBC implementation of {@link CustomerRepository}. */
public final class JdbcCustomerRepository implements CustomerRepository {

    private static final String COLUMNS = "id, user_id, name, phone, email, vehicle_number, created_at, updated_at";

    private static final RowMapper<Customer> ROW = (rs, row) -> CustomerRestorer.restore(
            rs.getLong("id"), Columns.longOrNull(rs, "user_id"), rs.getString("name"),
            rs.getString("phone"), rs.getString("email"), rs.getString("vehicle_number"),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcCustomerRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Customer save(Customer customer) {
        Objects.requireNonNull(customer, "customer");
        if (customer.isNew()) {
            customer.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO customers (user_id, name, phone, email, vehicle_number, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    customer.userId(), customer.name(), customer.phone(), customer.email(), customer.vehicleNumber(),
                    customer.createdAt(), customer.updatedAt());
            customer.assignId(id);
            return findById(id).orElseThrow();
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE customers SET name = ?, email = ?, vehicle_number = ?, updated_at = ?
                 WHERE id = ?""",
                customer.name(), customer.email(), customer.vehicleNumber(), now, customer.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("Customer", customer.id());
        }
        customer.markUpdated(now);
        return findById(customer.id()).orElseThrow();
    }

    @Override
    public Optional<Customer> findById(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM customers WHERE id = ?", ROW, id);
    }

    @Override
    public Optional<Customer> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM customers WHERE id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public Optional<Customer> findByPhone(String phone) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM customers WHERE phone = ?", ROW,
                Customer.normalizePhone(phone));
    }

    @Override
    public Map<Long, Customer> findByIds(Collection<Long> ids) {
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        StringJoiner placeholders = new StringJoiner(", ");
        distinct.forEach(ignored -> placeholders.add("?"));
        List<Customer> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM customers WHERE id IN (" + placeholders + ")", ROW, distinct.toArray());
        Map<Long, Customer> map = new LinkedHashMap<>();
        rows.forEach(c -> map.put(c.id(), c));
        return map;
    }
}
