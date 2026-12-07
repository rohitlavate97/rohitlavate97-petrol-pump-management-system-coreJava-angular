package com.petrolpump.enums;

/**
 * Account state; matches the {@code users_status_check} constraint.
 */
public enum UserStatus {
    /** May log in. */
    ACTIVE,
    /** Temporarily blocked, e.g. after too many failed logins (Phase 7C). */
    LOCKED,
    /** Switched off by an administrator. */
    DISABLED;

    public boolean canLogIn() {
        return this == ACTIVE;
    }
}
