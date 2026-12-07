package com.petrolpump.service.user;

import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.entity.User;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.AccessDeniedException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.mapper.UserMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.auth.RefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.repository.user.UserSearchCriteria;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Default {@link UserAdminService}.
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li>No one changes their own roles or status (409 SELF_MODIFICATION).</li>
 *   <li>Touching a privileged account (ADMIN or SUPER_ADMIN, before or after the change) needs
 *       PRIVILEGED_ROLE_ASSIGN - an ADMIN can't demote, lock or promote another ADMIN.</li>
 *   <li>The last active SUPER_ADMIN can't be demoted, locked or disabled (409 LAST_SUPER_ADMIN).
 *       Every change first locks the SUPER_ADMIN role row, so concurrent changes are serialized
 *       and the count can't go stale between check and update.</li>
 *   <li>Removing a role, locking or disabling revokes the user's sessions: lost rights take effect
 *       at once rather than at the next refresh.</li>
 * </ul>
 * Every change is audited with its before and after values.
 */
public final class DefaultUserAdminService implements UserAdminService {

    static final Set<RoleCode> PRIVILEGED_ROLES = EnumSet.of(RoleCode.ADMIN, RoleCode.SUPER_ADMIN);

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultUserAdminService(UserRepository users, RefreshTokenRepository refreshTokens, TransactionOperations transactions,
                            AuditLogger auditLogger, Clock clock) {
        this.users = Objects.requireNonNull(users, "users");
        this.refreshTokens = Objects.requireNonNull(refreshTokens, "refreshTokens");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Page<UserResponse> list(UserSearchCriteria criteria, PageRequest request) {
        return users.search(criteria, request).map(UserMapper::toResponse);
    }

    /** @throws ResourceNotFoundException (404) for unknown or deleted users */
    @Override
    public UserResponse get(long userId) {
        return UserMapper.toResponse(load(userId));
    }

    /**
     * Replaces the user's roles with {@code newRoles} (at least one).
     *
     * @throws BusinessRuleException (409) self-modification or last SUPER_ADMIN
     * @throws AccessDeniedException (403) privileged account without PRIVILEGED_ROLE_ASSIGN
     */
    @Override
    public UserResponse changeRoles(AuthenticatedUser actor, long targetId, Set<RoleCode> newRoles, RequestMetadata metadata) {
        if (newRoles.isEmpty()) {
            throw new IllegalArgumentException("newRoles must not be empty");
        }
        refuseSelf(actor, targetId);
        return transactions.inTransaction(() -> {
            users.lockRole(RoleCode.SUPER_ADMIN);
            User target = load(targetId);
            Set<RoleCode> before = copy(target.roles());
            Set<RoleCode> after = copy(newRoles);
            requirePrivilegeFor(actor, before, after);
            if (before.contains(RoleCode.SUPER_ADMIN) && !after.contains(RoleCode.SUPER_ADMIN)) {
                refuseLastSuperAdmin(target);
            }
            if (before.equals(after)) {
                return UserMapper.toResponse(target);
            }
            before.stream().filter(role -> !after.contains(role)).forEach(target::revoke);
            after.forEach(target::grant);
            users.save(target);
            if (!after.containsAll(before)) {
                refreshTokens.revokeAllForUser(target.id(), clock.instant());
            }
            auditLogger.record(new AuditEvent("USER_ROLES_CHANGED", "User", target.id(), actor.userId(),
                    Map.of("before", names(before), "after", names(after)), metadata));
            return UserMapper.toResponse(target);
        });
    }

    /**
     * Sets the account status. Re-activating also lifts a temporary login lock-out.
     *
     * @throws BusinessRuleException (409) self-modification or last SUPER_ADMIN
     * @throws AccessDeniedException (403) privileged account without PRIVILEGED_ROLE_ASSIGN
     */
    @Override
    public UserResponse changeStatus(AuthenticatedUser actor, long targetId, UserStatus newStatus, RequestMetadata metadata) {
        Objects.requireNonNull(newStatus, "newStatus");
        refuseSelf(actor, targetId);
        return transactions.inTransaction(() -> {
            users.lockRole(RoleCode.SUPER_ADMIN);
            User target = load(targetId);
            requirePrivilegeFor(actor, target.roles(), Set.of());
            if (newStatus != UserStatus.ACTIVE && target.hasRole(RoleCode.SUPER_ADMIN)) {
                refuseLastSuperAdmin(target);
            }
            UserStatus before = target.status();
            boolean lockedOut = target.isTemporarilyLocked(clock.instant());
            if (before == newStatus && !(newStatus == UserStatus.ACTIVE && lockedOut)) {
                return UserMapper.toResponse(target);
            }
            Instant now = clock.instant();
            if (newStatus == UserStatus.ACTIVE) {
                target.clearLockout();
            }
            target.changeStatus(newStatus);
            users.save(target);
            if (newStatus != UserStatus.ACTIVE) {
                refreshTokens.revokeAllForUser(target.id(), now);
            }
            auditLogger.record(new AuditEvent("USER_STATUS_CHANGED", "User", target.id(), actor.userId(),
                    Map.of("before", before.name(), "after", newStatus.name()), metadata));
            return UserMapper.toResponse(target);
        });
    }

    private User load(long userId) {
        return users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }

    private static void refuseSelf(AuthenticatedUser actor, long targetId) {
        if (actor.userId() == targetId) {
            throw new BusinessRuleException("SELF_MODIFICATION", "You cannot change your own roles or status");
        }
    }

    private static void requirePrivilegeFor(AuthenticatedUser actor, Collection<RoleCode> before, Collection<RoleCode> after) {
        boolean privileged = before.stream().anyMatch(PRIVILEGED_ROLES::contains) || after.stream().anyMatch(PRIVILEGED_ROLES::contains);
        if (privileged && !actor.hasPermission(Permission.PRIVILEGED_ROLE_ASSIGN)) {
            throw new AccessDeniedException("Only a SUPER_ADMIN may change administrator accounts");
        }
    }

    /** Called with the SUPER_ADMIN row locked, so the count is current until commit. */
    private void refuseLastSuperAdmin(User target) {
        if (target.status() == UserStatus.ACTIVE && users.countActiveWithRole(RoleCode.SUPER_ADMIN) <= 1) {
            throw new BusinessRuleException("LAST_SUPER_ADMIN",
                    "The last active SUPER_ADMIN cannot be demoted, locked or disabled");
        }
    }

    /** EnumSet.copyOf(Collection) throws for an empty collection, hence noneOf + addAll. */
    private static EnumSet<RoleCode> copy(Collection<RoleCode> roles) {
        EnumSet<RoleCode> copy = EnumSet.noneOf(RoleCode.class);
        copy.addAll(roles);
        return copy;
    }

    private static List<String> names(Set<RoleCode> roles) {
        return roles.stream().map(Enum::name).toList();
    }
}
