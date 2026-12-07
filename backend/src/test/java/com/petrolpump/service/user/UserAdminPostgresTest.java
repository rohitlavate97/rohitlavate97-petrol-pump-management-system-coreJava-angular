package com.petrolpump.service.user;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.auth.JdbcRefreshTokenRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.user.JdbcUserRepository;
import com.petrolpump.repository.user.UserSearchCriteria;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Search and the last-SUPER_ADMIN guarantee against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class UserAdminPostgresTest {

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcUserRepository users;
    private DefaultUserAdminService service;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
        Clock clock = Clock.systemUTC();
        users = new JdbcUserRepository(jdbc, transactions, clock);
        service = new DefaultUserAdminService(users, new JdbcRefreshTokenRepository(jdbc), transactions,
                new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock), clock);
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
            database.close();
        }
    }

    private User save(String username, String fullName, RoleCode... roles) {
        User user = new User(username, username + "@example.in", "$2a$04$hash", fullName);
        for (RoleCode role : roles) {
            user.grant(role);
        }
        return users.save(user);
    }

    @Test
    @DisplayName("search: role filter keeps all roles listed; wildcards in the term match literally")
    void search() {
        save("asha_k", "Asha Kulkarni", RoleCode.MANAGER, RoleCode.EMPLOYEE);
        save("ashaxk", "Asha X", RoleCode.EMPLOYEE);
        save("ravi", "Ravi Sharma", RoleCode.CUSTOMER);
        PageRequest page = new PageRequest(0, 10, Sort.by(Sort.Order.asc("username")));

        List<User> managers = users.search(new UserSearchCriteria(RoleCode.MANAGER, null, null), page).content();
        List<User> literal = users.search(new UserSearchCriteria(null, null, "asha_"), page).content();
        List<User> byName = users.search(new UserSearchCriteria(null, UserStatus.ACTIVE, "SHARMA"), page).content();

        assertEquals(Set.of(RoleCode.MANAGER, RoleCode.EMPLOYEE), managers.get(0).roles());
        assertEquals(List.of("asha_k"), literal.stream().map(User::username).toList(), "'_' is not a wildcard");
        assertEquals(List.of("ravi"), byName.stream().map(User::username).toList());
    }

    @Test
    @DisplayName("two SUPER_ADMINs demoting each other at once: exactly one succeeds, one SUPER_ADMIN remains")
    void concurrentDemotion() throws Exception {
        User first = save("root1", "Root One", RoleCode.SUPER_ADMIN);
        User second = save("root2", "Root Two", RoleCode.SUPER_ADMIN);
        AuthenticatedUser firstActor = new AuthenticatedUser(first.id(), "root1", Set.of(RoleCode.SUPER_ADMIN));
        AuthenticatedUser secondActor = new AuthenticatedUser(second.id(), "root2", Set.of(RoleCode.SUPER_ADMIN));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        int succeeded = 0;
        int refused = 0;
        try {
            List<Callable<Object>> demotions = List.of(
                    () -> { start.await(); return service.changeRoles(firstActor, second.id(), Set.of(RoleCode.ADMIN), RequestMetadata.none()); },
                    () -> { start.await(); return service.changeRoles(secondActor, first.id(), Set.of(RoleCode.ADMIN), RequestMetadata.none()); });
            List<Future<Object>> results = demotions.stream().map(pool::submit).toList();
            start.countDown();
            for (Future<Object> result : results) {
                try {
                    result.get(30, TimeUnit.SECONDS);
                    succeeded++;
                } catch (ExecutionException e) {
                    assertTrue(e.getCause() instanceof BusinessRuleException, String.valueOf(e.getCause()));
                    assertEquals("LAST_SUPER_ADMIN", ((BusinessRuleException) e.getCause()).errorCode());
                    refused++;
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, succeeded);
        assertEquals(1, refused);
        assertEquals(1L, users.countActiveWithRole(RoleCode.SUPER_ADMIN));
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM audit_logs WHERE action = 'USER_ROLES_CHANGED'"));
    }
}
