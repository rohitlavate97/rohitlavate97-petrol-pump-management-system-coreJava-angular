package com.petrolpump.repository.user;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** JdbcUserRepository against the migrated schema (opt-in, see PostgresIntegrationTest). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class JdbcUserRepositoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-11-23T04:30:00.123456Z");

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcUserRepository users;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");   // test database only
        users = new JdbcUserRepository(jdbc, transactions, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
            database.close();
        }
    }

    private static User user(String username, String email, RoleCode... roles) {
        User user = new User(username, email, "$2a$04$abcdefghijklmnopqrstuuJ1lXQh8tFzGQ5YHMd1E2uO4UuCbFi2y", "Test User");
        for (RoleCode role : roles) {
            user.grant(role);
        }
        return user;
    }

    @Test
    @DisplayName("save and load a user with roles in one round trip; lookups ignore case")
    void saveAndFind() {
        User saved = users.save(user("Asha.K", "Asha.K@Example.in", RoleCode.EMPLOYEE, RoleCode.MANAGER));

        User loaded = users.findByUsername("ASHA.K").orElseThrow();

        assertEquals(saved.id(), loaded.id());
        assertEquals("asha.k@example.in", loaded.email());
        assertEquals(Set.of(RoleCode.EMPLOYEE, RoleCode.MANAGER), loaded.roles());
        assertEquals(NOW, loaded.createdAt());
        assertTrue(users.existsByEmail("asha.k@EXAMPLE.IN"));
    }

    @Test
    @DisplayName("update replaces mutable fields and roles")
    void update() {
        User saved = users.save(user("ravi", "ravi@example.in", RoleCode.CUSTOMER));
        saved.changeFullName("Ravi Sharma");
        saved.changeStatus(UserStatus.LOCKED);
        saved.revoke(RoleCode.CUSTOMER);
        saved.grant(RoleCode.EMPLOYEE);

        users.save(saved);

        User loaded = users.findById(saved.id()).orElseThrow();
        assertEquals("Ravi Sharma", loaded.fullName());
        assertEquals(UserStatus.LOCKED, loaded.status());
        assertEquals(Set.of(RoleCode.EMPLOYEE), loaded.roles());
    }

    @Test
    @DisplayName("duplicate usernames and e-mails hit the named unique indexes, case-insensitively")
    void uniqueness() {
        users.save(user("asha.k", "asha.k@example.in"));

        DataIntegrityViolationException name = assertThrows(DataIntegrityViolationException.class,
                () -> users.save(user("ASHA.K", "other@example.in")));
        DataIntegrityViolationException email = assertThrows(DataIntegrityViolationException.class,
                () -> users.save(user("other", "ASHA.K@example.in")));

        assertEquals("users_username_key", name.constraint());
        assertEquals("users_email_key", email.constraint());
        assertEquals(1L, users.count(), "the failed inserts left nothing behind (one transaction each)");
    }

    @Test
    @DisplayName("the database itself refuses non-normalized usernames")
    void lowercaseCheck() {
        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "Asha", "asha@example.in", "x", "Asha"));

        assertEquals("users_username_lowercase", e.constraint());
    }

    @Test
    @DisplayName("soft delete hides the user and frees the username")
    void softDelete() {
        User saved = users.save(user("asha.k", "asha.k@example.in"));

        assertTrue(users.deleteById(saved.id()));
        assertFalse(users.deleteById(saved.id()));
        assertTrue(users.findById(saved.id()).isEmpty());
        assertFalse(users.existsByUsername("asha.k"));

        users.save(user("asha.k", "asha.k@example.in"));   // allowed again: partial unique index
        assertEquals(1L, users.count());
    }

    @Test
    @DisplayName("paging sorts by whitelisted fields")
    void paging() {
        for (String name : List.of("charu", "asha", "bala")) {
            users.save(user(name, name + "@example.in"));
        }

        Page<User> page = users.findAll(new PageRequest(0, 2, Sort.by(Sort.Order.desc("username"))));

        assertEquals(List.of("charu", "bala"), page.content().stream().map(User::username).toList());
        assertEquals(3L, page.totalElements());
    }
}
