package com.petrolpump.entity;

import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * A login account (table {@code users}).
 *
 * <p>Usernames and e-mails are normalized (trimmed, lower-case) on the way in, so
 * {@code Asha.K} and {@code asha.k} are the same account; the database enforces the stored form.
 * The password hash never appears in {@link #toString()} and never leaves the service layer.
 */
public final class User extends BaseEntity {

    private String username;
    private String email;
    private String passwordHash;
    private String fullName;
    private String phone;
    private UserStatus status = UserStatus.ACTIVE;
    private int failedLoginAttempts;
    private Instant lastLoginAt;
    private Instant lockedUntil;
    private final EnumSet<RoleCode> roles = EnumSet.noneOf(RoleCode.class);

    /** A new account. */
    public User(String username, String email, String passwordHash, String fullName) {
        this.username = normalizeUsername(username);
        this.email = normalizeEmail(email);
        this.passwordHash = requireText(passwordHash, "passwordHash");
        this.fullName = requireText(fullName, "fullName").strip();
    }

    /** Deep copy (roles included), for repositories that hand out copies. */
    public User(User source) {
        super(source);
        this.username = source.username;
        this.email = source.email;
        this.passwordHash = source.passwordHash;
        this.fullName = source.fullName;
        this.phone = source.phone;
        this.status = source.status;
        this.failedLoginAttempts = source.failedLoginAttempts;
        this.lastLoginAt = source.lastLoginAt;
        this.lockedUntil = source.lockedUntil;
        this.roles.addAll(source.roles);
    }

    /** {@code "  Asha.K "} becomes {@code "asha.k"}; {@code Locale.ROOT} avoids the Turkish-i problem. */
    public static String normalizeUsername(String username) {
        return requireText(username, "username").strip().toLowerCase(Locale.ROOT);
    }

    public static String normalizeEmail(String email) {
        return requireText(email, "email").strip().toLowerCase(Locale.ROOT);
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    // ---------------------------------------------------------------- state changes

    public void changeEmail(String newEmail) {
        this.email = normalizeEmail(newEmail);
    }

    public void changePasswordHash(String newPasswordHash) {
        this.passwordHash = requireText(newPasswordHash, "passwordHash");
    }

    public void changeFullName(String newFullName) {
        this.fullName = requireText(newFullName, "fullName").strip();
    }

    public void changePhone(String newPhone) {
        this.phone = newPhone == null || newPhone.isBlank() ? null : newPhone.strip();
    }

    public void grant(RoleCode role) {
        roles.add(Objects.requireNonNull(role, "role"));
    }

    public void revoke(RoleCode role) {
        roles.remove(role);
    }

    public void changeStatus(UserStatus newStatus) {
        this.status = Objects.requireNonNull(newStatus, "newStatus");
    }

    /** @return attempts so far, for the lock-out decision (Phase 7C) */
    public int recordFailedLogin() {
        return ++failedLoginAttempts;
    }

    public void recordSuccessfulLogin(Instant at) {
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
        this.lastLoginAt = Objects.requireNonNull(at, "at");
    }

    /** Temporarily locks the account (failed-login lock-out) and restarts the attempt count. */
    public void lockUntil(Instant until) {
        this.lockedUntil = Objects.requireNonNull(until, "until");
        this.failedLoginAttempts = 0;
    }

    /** Lifts a temporary lock-out and forgets failed attempts (after a successful password reset). */
    public void clearLockout() {
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    /** Whether a temporary lock-out is in force at {@code now}. */
    public boolean isTemporarilyLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /** Restores persisted counters when loading from the database. */
    void restoreLoginState(int failedAttempts, Instant lastLogin, Instant lockedUntilTime) {
        if (failedAttempts < 0) {
            throw new IllegalArgumentException("failedAttempts must not be negative");
        }
        this.failedLoginAttempts = failedAttempts;
        this.lastLoginAt = lastLogin;
        this.lockedUntil = lockedUntilTime;
    }

    // ---------------------------------------------------------------- accessors

    public String username() {
        return username;
    }

    public String email() {
        return email;
    }

    /** For the password hasher only - never serialize it. */
    public String passwordHash() {
        return passwordHash;
    }

    public String fullName() {
        return fullName;
    }

    public String phone() {
        return phone;
    }

    public UserStatus status() {
        return status;
    }

    public int failedLoginAttempts() {
        return failedLoginAttempts;
    }

    public Instant lastLoginAt() {
        return lastLoginAt;
    }

    public Instant lockedUntil() {
        return lockedUntil;
    }

    /** Read-only view; change roles through {@link #grant} / {@link #revoke}. */
    public Set<RoleCode> roles() {
        return Collections.unmodifiableSet(roles);
    }

    public boolean hasRole(RoleCode role) {
        return roles.contains(role);
    }
}
