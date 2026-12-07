package com.petrolpump.entity;

import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserTest {

    private static final String HASH = "$2a$12$abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ012";

    private static User asha() {
        return new User("  Asha.K ", " Asha.K@Example.IN ", HASH, "  Asha Kulkarni ");
    }

    @Test
    @DisplayName("username and e-mail are trimmed and lower-cased; full name trimmed")
    void normalization() {
        User user = asha();

        assertEquals("asha.k", user.username());
        assertEquals("asha.k@example.in", user.email());
        assertEquals("Asha Kulkarni", user.fullName());
        assertEquals(UserStatus.ACTIVE, user.status());
    }

    @Test
    @DisplayName("normalization uses Locale.ROOT, not the default locale (Turkish-i)")
    void localeIndependent() {
        Locale previous = Locale.getDefault();
        try {
            // In Turkish, "I".toLowerCase() is a dotless "ı" - a default-locale lower-casing would
            // turn INDIRA into "ındıra", a different username.
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("ındıra", "INDIRA".toLowerCase());

            assertEquals("indira", User.normalizeUsername("INDIRA"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    @DisplayName("blank required values are rejected")
    void requiredValues() {
        assertThrows(IllegalArgumentException.class, () -> new User(" ", "a@b.in", HASH, "A"));
        assertThrows(IllegalArgumentException.class, () -> new User("a", "a@b.in", "", "A"));
    }

    @Test
    @DisplayName("roles: grant, revoke, read-only view")
    void roles() {
        User user = asha();
        user.grant(RoleCode.CUSTOMER);
        user.grant(RoleCode.EMPLOYEE);
        user.revoke(RoleCode.EMPLOYEE);

        assertEquals(Set.of(RoleCode.CUSTOMER), user.roles());
        assertTrue(user.hasRole(RoleCode.CUSTOMER));
        assertThrows(UnsupportedOperationException.class, () -> user.roles().add(RoleCode.ADMIN));
    }

    @Test
    @DisplayName("the copy constructor copies roles deeply")
    void deepCopy() {
        User original = asha();
        original.grant(RoleCode.CUSTOMER);
        User copy = new User(original);

        copy.grant(RoleCode.ADMIN);

        assertFalse(original.hasRole(RoleCode.ADMIN));
        assertEquals("asha.k", copy.username());
    }

    @Test
    @DisplayName("login counters: failures accumulate, a success resets them")
    void loginCounters() {
        User user = asha();
        assertEquals(1, user.recordFailedLogin());
        assertEquals(2, user.recordFailedLogin());

        user.recordSuccessfulLogin(Instant.parse("2026-11-23T04:30:00Z"));

        assertEquals(0, user.failedLoginAttempts());
        assertEquals(Instant.parse("2026-11-23T04:30:00Z"), user.lastLoginAt());
    }

    @Test
    @DisplayName("the password hash never appears in toString")
    void noHashInToString() {
        assertFalse(asha().toString().contains(HASH));
    }

    @Test
    @DisplayName("restore rebuilds stored state including id, timestamps, counters and roles")
    void restore() {
        Instant created = Instant.parse("2026-11-01T00:00:00Z");
        Instant updated = Instant.parse("2026-11-20T00:00:00Z");

        User user = UserRestorer.restore(7, "asha.k", "asha.k@example.in", HASH, "Asha", null, UserStatus.LOCKED,
                3, null, null, created, updated, Set.of(RoleCode.EMPLOYEE));

        assertEquals(7L, user.id());
        assertEquals(created, user.createdAt());
        assertEquals(updated, user.updatedAt());
        assertEquals(UserStatus.LOCKED, user.status());
        assertEquals(3, user.failedLoginAttempts());
        assertNull(user.phone());
        assertEquals(Set.of(RoleCode.EMPLOYEE), user.roles());
    }

    @Test
    @DisplayName("temporary lock-out: in force until the instant, restarts the count, cleared by a success")
    void temporaryLock() {
        Instant now = Instant.parse("2026-11-24T04:30:00Z");
        User user = asha();
        user.recordFailedLogin();
        user.lockUntil(now.plusSeconds(900));

        assertTrue(user.isTemporarilyLocked(now));
        assertFalse(user.isTemporarilyLocked(now.plusSeconds(900)));
        assertEquals(0, user.failedLoginAttempts());
        user.recordSuccessfulLogin(now);
        assertFalse(user.isTemporarilyLocked(now));
        assertNull(user.lockedUntil());
    }
}
