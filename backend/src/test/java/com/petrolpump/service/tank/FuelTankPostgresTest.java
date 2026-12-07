package com.petrolpump.service.tank;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tanks, the ledger and the schema's invariants against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class FuelTankPostgresTest {

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcFuelCategoryRepository categories;
    private JdbcStockLedgerRepository ledger;
    private DefaultFuelTankService service;
    private AuthenticatedUser admin;
    private long petrolId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        Clock clock = Clock.systemUTC();
        categories = new JdbcFuelCategoryRepository(jdbc, clock);
        ledger = new JdbcStockLedgerRepository(jdbc);
        service = new DefaultFuelTankService(new JdbcFuelTankRepository(jdbc, clock), ledger, categories, transactions,
                new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock), clock);
        long adminId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "admin", "admin@example.in", "$2a$04$hash", "Admin");
        admin = new AuthenticatedUser(adminId, "admin", Set.of(RoleCode.ADMIN));
        petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
    }

    private void clean() {
        jdbc.update("TRUNCATE fuel_stock_transactions, fuel_tanks, fuel_price_history, fuel_categories RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    @Test
    @DisplayName("creating a tank writes the opening movement to the real ledger")
    void openingInLedger() {
        long tankId = service.create(admin, new FuelTankRequests.Create("T1", petrolId, new BigDecimal("20000"),
                new BigDecimal("2000"), new BigDecimal("5000.5")), RequestMetadata.none()).id();

        StockMovement opening = ledger.findByTank(tankId, new PageRequest(0, 10, StockLedgerRepository.SORT_FIELDS.defaultSort()))
                .content().get(0);

        assertEquals(StockMovementType.OPENING, opening.type());
        assertEquals(0, new BigDecimal("5000.5").compareTo(opening.balanceAfterLitres()));
        assertEquals(admin.userId(), opening.createdBy());
    }

    @Test
    @DisplayName("the CHECK constraint refuses stock above capacity even when the application is bypassed")
    void checkConstraint() {
        long tankId = service.create(admin, new FuelTankRequests.Create("T1", petrolId, new BigDecimal("1000"),
                BigDecimal.ZERO, null), RequestMetadata.none()).id();

        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE fuel_tanks SET current_stock_litres = 1000.001 WHERE id = ?", tankId));

        assertEquals(DataIntegrityViolationException.Kind.CHECK, e.kind());
        assertEquals("fuel_tanks_stock_within_capacity", e.constraint());
    }

    @Test
    @DisplayName("a category is in use while live tanks hold it; the foreign key blocks a hard delete")
    void categoryInUse() {
        service.create(admin, new FuelTankRequests.Create("T1", petrolId, new BigDecimal("1000"), BigDecimal.ZERO, null),
                RequestMetadata.none());

        assertTrue(categories.isInUse(petrolId));
        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM fuel_categories WHERE id = ?", petrolId));
        assertEquals(DataIntegrityViolationException.Kind.FOREIGN_KEY, e.kind());

        long emptyTankId = service.list(null, petrolId, null, new PageRequest(0, 10,
                JdbcFuelTankRepository.SORT_FIELDS.defaultSort())).content().get(0).id();
        service.delete(admin, emptyTankId, RequestMetadata.none());
        assertFalse(categories.isInUse(petrolId), "soft-deleted tanks no longer count");
    }
}
