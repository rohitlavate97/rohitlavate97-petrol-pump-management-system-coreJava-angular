package com.petrolpump.service.dispenser;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.dispenser.DispenserResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.dispenser.JdbcDispenserRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Dispensers against PostgreSQL: SQL, V9 constraints and the unique-index race (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class DispenserPostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcDispenserRepository dispensers;
    private DefaultDispenserService service;
    private AuthenticatedUser admin;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        dispensers = new JdbcDispenserRepository(jdbc, clock);
        service = new DefaultDispenserService(dispensers, transactions, new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock));
        long adminId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "admin", "admin@example.in", "$2a$04$hash", "Admin");
        admin = new AuthenticatedUser(adminId, "admin", Set.of(RoleCode.ADMIN));
    }

    private void clean() {
        jdbc.update("TRUNCATE dispensers RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE audit_logs, users RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    private DispenserResponse create(String code, String serial, LocalDate installedOn) {
        return service.create(admin, new DispenserRequests.Create(code, "Island " + code, "Tokheim", serial, installedOn), NONE);
    }

    @Test
    @DisplayName("a dispenser round-trips through SQL, including the DATE column and a status change")
    void roundTrip() {
        long id = create("d1", "tk-100", LocalDate.of(2024, 5, 1)).id();
        service.changeStatus(admin, id, DispenserStatus.MAINTENANCE, NONE);

        Dispenser stored = dispensers.findById(id).orElseThrow();

        assertEquals("D1", stored.code());
        assertEquals("TK-100", stored.serialNumber());
        assertEquals(LocalDate.of(2024, 5, 1), stored.installedOn());
        assertEquals(DispenserStatus.MAINTENANCE, stored.status());
        assertEquals(2, jdbc.queryForLong("SELECT count(*) FROM audit_logs WHERE entity_type = 'Dispenser' AND entity_id = ?", id));
    }

    @Test
    @DisplayName("codes and serial numbers are unique among live rows; many dispensers may lack a serial; delete frees both")
    void uniqueness() {
        long d1 = create("D1", "TK-100", null).id();
        create("D2", null, null);
        create("D3", null, null);

        assertThrows(DuplicateResourceException.class, () -> create("d1", null, null));
        assertThrows(DuplicateResourceException.class, () -> create("D4", "tk-100", null));
        DataIntegrityViolationException raw = assertThrows(DataIntegrityViolationException.class,
                () -> dispensers.save(new Dispenser("D1", "Bypassing the service", null, null, null)));
        assertEquals("dispensers_code_key", raw.constraint());

        service.delete(admin, d1, NONE);
        create("D1", "TK-100", null);
        assertEquals(1, jdbc.queryForLong("SELECT count(*) FROM dispensers WHERE code = 'D1' AND deleted_at IS NOT NULL"));
    }

    @Test
    @DisplayName("the V9 checks hold when the application is bypassed")
    void checks() {
        DataIntegrityViolationException lower = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO dispensers (code, name) VALUES ('d9', 'Lower')"));
        DataIntegrityViolationException blank = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO dispensers (code, name) VALUES ('D9', '   ')"));
        DataIntegrityViolationException status = assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO dispensers (code, name, status) VALUES ('D9', 'X', 'BROKEN')"));

        assertEquals("dispensers_code_upper", lower.constraint());
        assertEquals("dispensers_name_not_blank", blank.constraint());
        assertEquals("dispensers_status_check", status.constraint());
    }

    @Test
    @DisplayName("search: status, code or name ignoring case, LIKE wildcards taken literally; NULL dates last when ascending")
    void search() {
        create("D1", null, LocalDate.of(2024, 5, 1));
        long d2 = create("D2", null, null).id();
        create("D3", null, LocalDate.of(2020, 1, 15));
        service.update(admin, d2, new DispenserRequests.Update("D2", "100% diesel lane", null, null, null), NONE);
        PageRequest byInstalled = new PageRequest(0, 10, Sort.by(Sort.Order.asc("installedOn")));

        assertEquals(List.of("D3", "D1", "D2"), dispensers.search(null, null, byInstalled).content().stream().map(Dispenser::code).toList());
        assertEquals(List.of("D2"), dispensers.search(null, "0% D", byInstalled).content().stream().map(Dispenser::code).toList());
        assertEquals(2, dispensers.search(DispenserStatus.ACTIVE, "ISLAND", byInstalled).totalElements());
        assertTrue(dispensers.search(null, "%", byInstalled).content().stream().allMatch(d -> d.name().contains("%")));
        assertNull(dispensers.findById(d2).orElseThrow().installedOn());
    }

    @Test
    @DisplayName("eight concurrent creates of the same code: exactly one wins, the rest are 409 - the index closes the race")
    void concurrentCreates() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < threads; t++) {
                int n = t;
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        service.create(admin, new DispenserRequests.Create("D1", "Attempt " + n, null, null, null), NONE);
                        return true;
                    } catch (DuplicateResourceException e) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int won = 0;
            for (Future<Boolean> future : futures) {
                won += future.get(30, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertEquals(1, won);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, dispensers.count());
        assertFalse(dispensers.existsByCode("D1", dispensers.findAll().get(0).id()));
    }
}
