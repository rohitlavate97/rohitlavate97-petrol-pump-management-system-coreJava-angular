package com.petrolpump.entity;

import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;

import java.time.Instant;
import java.util.Set;

/**
 * Rebuilds a {@link User} from stored columns (used by row mappers). Kept apart from the public
 * constructor so application code cannot fabricate ids, timestamps or login counters.
 */
public final class UserRestorer {

    private UserRestorer() {
        throw new AssertionError("Utility class");
    }

    /** One parameter per stored column, on purpose: the row mapper passes them straight through. */
    public static User restore(long id, String username, String email, String passwordHash, String fullName, String phone,
                               UserStatus status, int failedLoginAttempts, Instant lastLoginAt, Instant lockedUntil,
                               Instant createdAt, Instant updatedAt, Set<RoleCode> roles) {
        User user = new User(username, email, passwordHash, fullName);
        user.assignId(id);
        user.markCreated(createdAt);
        user.markUpdated(updatedAt);
        user.changePhone(phone);
        user.changeStatus(status);
        user.restoreLoginState(failedLoginAttempts, lastLoginAt, lockedUntil);
        roles.forEach(user::grant);
        return user;
    }
}
