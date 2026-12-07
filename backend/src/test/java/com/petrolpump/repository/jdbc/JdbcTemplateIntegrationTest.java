package com.petrolpump.repository.jdbc;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.exception.DataIntegrityViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** JdbcTemplate against real PostgreSQL (opt-in, see PostgresIntegrationTest for how to run). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class JdbcTemplateIntegrationTest {

    record Item(long id, String code, BigDecimal price, Long parentId, Instant createdAt, LocalDate businessDate, String note) {
    }

    private static final RowMapper<Item> ITEM = (rs, row) -> new Item(
            rs.getLong("id"), rs.getString("code"), Columns.decimal(rs, "price"), Columns.longOrNull(rs, "parent_id"),
            Columns.instant(rs, "created_at"), Columns.localDate(rs, "business_date"), rs.getString("note"));

    private static final String INSERT =
            "INSERT INTO jdbc_it_items (code, price, parent_id, created_at, business_date, note) VALUES (?, ?, ?, ?, ?, ?)";

    private Database database;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        jdbc = new JdbcTemplate(new DataSourceConnectionProvider(database.dataSource()));
        jdbc.update("DROP TABLE IF EXISTS jdbc_it_items");
        jdbc.update("""
                CREATE TABLE jdbc_it_items (
                    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    code          VARCHAR(40)    NOT NULL UNIQUE,
                    price         NUMERIC(10, 2) NOT NULL CHECK (price > 0),
                    parent_id     BIGINT REFERENCES jdbc_it_items (id),
                    created_at    TIMESTAMPTZ    NOT NULL,
                    business_date DATE,
                    note          TEXT
                )""");
    }

    @AfterEach
    void tearDown() {
        // setUp may have failed to connect: don't bury its error under a NullPointerException.
        if (database != null) {
            jdbc.update("DROP TABLE IF EXISTS jdbc_it_items");
            database.close();
        }
    }

    private long insert(String code, String price, Long parentId) {
        return jdbc.insertAndReturnId(INSERT, code, new BigDecimal(price), parentId,
                Instant.parse("2026-11-22T04:30:00.123456Z"), LocalDate.of(2026, 11, 22), null);
    }

    @Test
    @DisplayName("generated ids, exact decimals, timestamps, dates and NULLs round-trip")
    void roundTrip() {
        long id = insert("PETROL", "105.50", null);

        Item item = jdbc.queryForObject("SELECT * FROM jdbc_it_items WHERE id = ?", ITEM, id);

        assertEquals(new BigDecimal("105.50"), item.price());
        assertEquals(Instant.parse("2026-11-22T04:30:00.123456Z"), item.createdAt());   // microsecond precision
        assertEquals(LocalDate.of(2026, 11, 22), item.businessDate());
        assertNull(item.parentId());
        assertNull(item.note());
        assertTrue(insert("DIESEL", "92.35", id) > id);
    }

    @Test
    @DisplayName("constraint violations arrive with the right kind and constraint name")
    void constraintViolations() {
        insert("PETROL", "105.50", null);

        DataIntegrityViolationException unique = assertThrows(DataIntegrityViolationException.class,
                () -> insert("PETROL", "1.00", null));
        DataIntegrityViolationException check = assertThrows(DataIntegrityViolationException.class,
                () -> insert("CNG", "0", null));
        DataIntegrityViolationException foreignKey = assertThrows(DataIntegrityViolationException.class,
                () -> insert("LPG", "1.00", 999_999L));

        assertEquals(DataIntegrityViolationException.Kind.UNIQUE, unique.kind());
        assertEquals("jdbc_it_items_code_key", unique.constraint());
        assertEquals(DataIntegrityViolationException.Kind.CHECK, check.kind());
        assertEquals(DataIntegrityViolationException.Kind.FOREIGN_KEY, foreignKey.kind());
    }

    @Test
    @DisplayName("batch insert in one round trip")
    void batch() {
        Instant now = Instant.parse("2026-11-22T04:30:00Z");
        int[] counts = jdbc.batchUpdate(INSERT, List.of(
                new Object[] {"A", new BigDecimal("1.00"), null, now, null, null},
                new Object[] {"B", new BigDecimal("2.00"), null, now, null, null},
                new Object[] {"C", new BigDecimal("3.00"), null, now, null, null}));

        assertEquals(3, counts.length);
        assertEquals(3L, jdbc.queryForLong("SELECT count(*) FROM jdbc_it_items"));
    }

    @Test
    @DisplayName("an injection attempt in a parameter is stored as plain text")
    void parametersPreventInjection() {
        String attack = "x'); DROP TABLE jdbc_it_items; --";

        insert(attack, "1.00", null);

        assertEquals(attack, jdbc.queryForObject("SELECT * FROM jdbc_it_items WHERE code = ?", ITEM, attack).code());
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM jdbc_it_items"));
    }
}
