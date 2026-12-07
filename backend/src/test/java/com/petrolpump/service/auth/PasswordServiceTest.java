package com.petrolpump.service.auth;

import com.petrolpump.config.PasswordResetConfig;
import com.petrolpump.dto.auth.ChangePasswordRequest;
import com.petrolpump.dto.auth.ResetPasswordRequest;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.InvalidResetTokenException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.repository.auth.InMemoryPasswordResetTokenRepository;
import com.petrolpump.repository.auth.InMemoryRefreshTokenRepository;
import com.petrolpump.repository.auth.RefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordServiceTest {

    private static final Instant T0 = Instant.parse("2026-11-26T04:30:00Z");
    private static final String OLD = "tanker arrives every tuesday";
    private static final String NEW = "diesel price changes friday";
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");

    private static final class MovableClock extends Clock {
        Instant now = T0;

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    /** Captures links instead of sending them. */
    private record SentLink(long userId, String link, Instant expiresAt) {
    }

    private final MovableClock clock = new MovableClock();
    private final List<SentLink> sent = new ArrayList<>();
    private InMemoryUserRepository users;
    private InMemoryRefreshTokenRepository refreshTokens;
    private InMemoryPasswordResetTokenRepository resetTokens;
    private RecordingAuditLogger audit;
    private PasswordHasher hasher;
    private PasswordService service;
    private User asha;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserRepository(clock);
        refreshTokens = new InMemoryRefreshTokenRepository();
        resetTokens = new InMemoryPasswordResetTokenRepository();
        audit = new RecordingAuditLogger();
        hasher = new PasswordHasher(4);
        asha = users.save(new User("asha.k", "asha@example.in", hasher.hash(OLD), "Asha Kulkarni"));
        service = new PasswordService(users, refreshTokens, resetTokens, hasher, new PasswordPolicy(),
                (user, link, expiresAt) -> sent.add(new SentLink(user.id(), link, expiresAt)),
                new PasswordResetConfig(Duration.ofMinutes(30), "http://localhost:4200/reset-password",
                        PasswordResetConfig.Notifier.DISABLED),
                TransactionOperations.passThrough(), audit, clock);
    }

    private AuthenticatedUser principal() {
        return new AuthenticatedUser(asha.id(), "asha.k", Set.of(RoleCode.CUSTOMER));
    }

    private void session() {
        refreshTokens.insert(new RefreshTokenRepository.NewRefreshToken(asha.id(), UUID.randomUUID().toString().repeat(2).substring(0, 64),
                UUID.randomUUID(), T0.plus(Duration.ofDays(7)), null, null, T0));
    }

    private String storedHash() {
        return users.findById(asha.id()).orElseThrow().passwordHash();
    }

    private static String field(ValidationException e) {
        return e.fieldErrors().get(0).field() + ": " + e.fieldErrors().get(0).message();
    }

    private String requestAndCaptureToken() {
        service.requestReset("ASHA@example.in", METADATA);
        String link = sent.get(sent.size() - 1).link();
        return link.substring(link.indexOf("token=") + "token=".length());
    }

    // ------------------------------------------------------------------ change

    @Test
    @DisplayName("change: new hash stored, every session revoked, audited")
    void change() {
        session();
        session();

        service.changePassword(principal(), new ChangePasswordRequest(OLD, NEW), METADATA);

        assertTrue(hasher.matches(NEW, storedHash()));
        assertTrue(refreshTokens.all().stream().allMatch(row -> row.isRevoked()));
        AuditEvent event = audit.events().get(audit.events().size() - 1);
        assertEquals("PASSWORD_CHANGED", event.action());
        assertEquals(2, event.changes().get("sessionsRevoked"));
    }

    @Test
    @DisplayName("change: wrong current password, policy violation and unchanged password are 422s")
    void changeRejected() {
        assertEquals("currentPassword: is incorrect", field(assertThrows(ValidationException.class,
                () -> service.changePassword(principal(), new ChangePasswordRequest("wrong one entirely", NEW), METADATA))));
        assertTrue(field(assertThrows(ValidationException.class,
                () -> service.changePassword(principal(), new ChangePasswordRequest(OLD, "password123"), METADATA)))
                .startsWith("newPassword: "));
        assertEquals("newPassword: must differ from the current password", field(assertThrows(ValidationException.class,
                () -> service.changePassword(principal(), new ChangePasswordRequest(OLD, OLD), METADATA))));
        assertTrue(hasher.matches(OLD, storedHash()), "nothing changed");
    }

    // ------------------------------------------------------------------ forgot

    @Test
    @DisplayName("forgot: an active account gets one hashed token and a link; older links stop working")
    void forgot() {
        String first = requestAndCaptureToken();
        String second = requestAndCaptureToken();

        assertEquals(2, sent.size());
        assertEquals(T0.plus(Duration.ofMinutes(30)), sent.get(1).expiresAt());
        assertTrue(sent.get(1).link().startsWith("http://localhost:4200/reset-password?token="));
        assertTrue(resetTokens.all().stream().noneMatch(row -> row.tokenHash().equals(second)), "only the hash is stored");
        assertThrows(InvalidResetTokenException.class,
                () -> service.resetPassword(new ResetPasswordRequest(first, NEW), METADATA));
    }

    @Test
    @DisplayName("forgot: unknown and inactive e-mails are silently ignored")
    void forgotSilent() {
        service.requestReset("nobody@example.in", METADATA);
        User user = users.findById(asha.id()).orElseThrow();
        user.changeStatus(UserStatus.DISABLED);
        users.save(user);
        service.requestReset("asha@example.in", METADATA);

        assertTrue(sent.isEmpty());
        assertTrue(resetTokens.all().isEmpty());
    }

    @Test
    @DisplayName("forgot: a failing notifier does not change the outcome for the caller")
    void notifierFailure() {
        PasswordService failing = new PasswordService(users, refreshTokens, resetTokens, hasher, new PasswordPolicy(),
                (user, link, expiresAt) -> {
                    throw new IllegalStateException("smtp down");
                },
                new PasswordResetConfig(Duration.ofMinutes(30), "http://localhost:4200/reset-password",
                        PasswordResetConfig.Notifier.DISABLED),
                TransactionOperations.passThrough(), audit, clock);

        failing.requestReset("asha@example.in", METADATA);   // no exception

        assertEquals(1, resetTokens.all().size());
    }

    // ------------------------------------------------------------------ reset

    @Test
    @DisplayName("reset: sets the password, clears the lock-out, revokes sessions, works once")
    void reset() {
        session();
        User user = users.findById(asha.id()).orElseThrow();
        user.lockUntil(T0.plusSeconds(900));
        users.save(user);
        String token = requestAndCaptureToken();

        service.resetPassword(new ResetPasswordRequest(token, NEW), METADATA);

        User after = users.findById(asha.id()).orElseThrow();
        assertTrue(hasher.matches(NEW, after.passwordHash()));
        assertNull(after.lockedUntil());
        assertTrue(refreshTokens.all().stream().allMatch(row -> row.isRevoked()));
        assertThrows(InvalidResetTokenException.class,
                () -> service.resetPassword(new ResetPasswordRequest(token, "another fresh passphrase"), METADATA));
    }

    @Test
    @DisplayName("reset: a policy violation does not burn the link")
    void policyFirst() {
        String token = requestAndCaptureToken();

        assertThrows(ValidationException.class,
                () -> service.resetPassword(new ResetPasswordRequest(token, "asha.k is me 2026"), METADATA));
        service.resetPassword(new ResetPasswordRequest(token, NEW), METADATA);

        assertTrue(hasher.matches(NEW, storedHash()));
    }

    @Test
    @DisplayName("reset: expired or unknown tokens are rejected")
    void invalidTokens() {
        String token = requestAndCaptureToken();
        clock.now = T0.plus(Duration.ofMinutes(30));

        assertThrows(InvalidResetTokenException.class,
                () -> service.resetPassword(new ResetPasswordRequest(token, NEW), METADATA));
        assertThrows(InvalidResetTokenException.class,
                () -> service.resetPassword(new ResetPasswordRequest("unknown-token", NEW), METADATA));
        assertFalse(hasher.matches(NEW, storedHash()));
    }
}
