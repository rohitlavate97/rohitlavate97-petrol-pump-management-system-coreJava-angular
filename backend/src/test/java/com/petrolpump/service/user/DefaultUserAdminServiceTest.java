package com.petrolpump.service.user;

import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.AccessDeniedException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.repository.auth.InMemoryRefreshTokenRepository;
import com.petrolpump.repository.auth.RefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultUserAdminServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-27T04:30:00Z");
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");

    private InMemoryUserRepository users;
    private InMemoryRefreshTokenRepository sessions;
    private RecordingAuditLogger audit;
    private DefaultUserAdminService service;
    private User root;
    private User admin;
    private User employee;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        users = new InMemoryUserRepository(clock);
        sessions = new InMemoryRefreshTokenRepository();
        audit = new RecordingAuditLogger();
        service = new DefaultUserAdminService(users, sessions, TransactionOperations.passThrough(), audit, clock);
        root = save("root", RoleCode.SUPER_ADMIN);
        admin = save("admin", RoleCode.ADMIN);
        employee = save("ravi", RoleCode.EMPLOYEE);
    }

    private User save(String username, RoleCode... roles) {
        User user = new User(username, username + "@example.in", "$2a$04$hash", username);
        for (RoleCode role : roles) {
            user.grant(role);
        }
        return users.save(user);
    }

    private static AuthenticatedUser actor(User user) {
        return new AuthenticatedUser(user.id(), user.username(), user.roles());
    }

    private void openSession(User user) {
        sessions.insert(new RefreshTokenRepository.NewRefreshToken(user.id(), UUID.randomUUID().toString().replace("-", "").repeat(2),
                UUID.randomUUID(), NOW.plusSeconds(3600), null, null, NOW));
    }

    private boolean sessionsRevoked(User user) {
        return sessions.all().stream().filter(row -> row.userId() == user.id()).allMatch(row -> row.isRevoked());
    }

    private AuditEvent lastAudit() {
        return audit.events().get(audit.events().size() - 1);
    }

    // ------------------------------------------------------------------ reading

    @Test
    @DisplayName("get returns the public profile; unknown users are 404")
    void get() {
        assertEquals("ravi", service.get(employee.id()).username());
        assertThrows(ResourceNotFoundException.class, () -> service.get(9_999));
    }

    // ------------------------------------------------------------------ roles

    @Test
    @DisplayName("an admin changes non-privileged roles; adding keeps sessions, removing revokes them")
    void changeRoles() {
        openSession(employee);

        UserResponse promoted = service.changeRoles(actor(admin), employee.id(), Set.of(RoleCode.EMPLOYEE, RoleCode.MANAGER), METADATA);

        assertEquals(List.of("MANAGER", "EMPLOYEE"), promoted.roles());
        assertFalse(sessionsRevoked(employee), "only added rights: sessions stay");
        assertEquals("USER_ROLES_CHANGED", lastAudit().action());
        assertEquals(Map.of("before", List.of("EMPLOYEE"), "after", List.of("MANAGER", "EMPLOYEE")), lastAudit().changes());
        assertEquals(admin.id(), lastAudit().actorUserId());

        service.changeRoles(actor(admin), employee.id(), Set.of(RoleCode.EMPLOYEE), METADATA);
        assertTrue(sessionsRevoked(employee), "a removed right takes effect at once");
    }

    @Test
    @DisplayName("privileged accounts need PRIVILEGED_ROLE_ASSIGN: an admin can't create or touch admins")
    void privileged() {
        assertThrows(AccessDeniedException.class,
                () -> service.changeRoles(actor(admin), employee.id(), Set.of(RoleCode.ADMIN), METADATA));
        assertThrows(AccessDeniedException.class,
                () -> service.changeRoles(actor(admin), root.id(), Set.of(RoleCode.SUPER_ADMIN, RoleCode.EMPLOYEE), METADATA));
        assertThrows(AccessDeniedException.class,
                () -> service.changeStatus(actor(admin), root.id(), UserStatus.LOCKED, METADATA));

        assertEquals(List.of("ADMIN"), service.changeRoles(actor(root), employee.id(), Set.of(RoleCode.ADMIN), METADATA).roles());
    }

    @Test
    @DisplayName("no one changes their own roles or status")
    void self() {
        BusinessRuleException roles = assertThrows(BusinessRuleException.class,
                () -> service.changeRoles(actor(root), root.id(), Set.of(RoleCode.EMPLOYEE), METADATA));
        assertThrows(BusinessRuleException.class, () -> service.changeStatus(actor(admin), admin.id(), UserStatus.DISABLED, METADATA));

        assertEquals("SELF_MODIFICATION", roles.errorCode());
    }

    @Test
    @DisplayName("the last active SUPER_ADMIN can't be demoted, locked or disabled - e.g. by a stale token")
    void lastSuperAdmin() {
        // A user demoted minutes ago still holds an access token claiming SUPER_ADMIN.
        AuthenticatedUser staleToken = new AuthenticatedUser(employee.id(), "ravi", Set.of(RoleCode.SUPER_ADMIN));

        BusinessRuleException demote = assertThrows(BusinessRuleException.class,
                () -> service.changeRoles(staleToken, root.id(), Set.of(RoleCode.EMPLOYEE), METADATA));
        assertThrows(BusinessRuleException.class, () -> service.changeStatus(staleToken, root.id(), UserStatus.DISABLED, METADATA));

        assertEquals("LAST_SUPER_ADMIN", demote.errorCode());
        assertTrue(users.findById(root.id()).orElseThrow().hasRole(RoleCode.SUPER_ADMIN));
    }

    @Test
    @DisplayName("with a second active SUPER_ADMIN, one may be demoted")
    void secondSuperAdmin() {
        User second = save("root2", RoleCode.SUPER_ADMIN);

        service.changeRoles(actor(root), second.id(), Set.of(RoleCode.ADMIN), METADATA);

        assertEquals(1L, users.countActiveWithRole(RoleCode.SUPER_ADMIN));
    }

    @Test
    @DisplayName("an unchanged role set is a no-op without an audit entry")
    void noOp() {
        service.changeRoles(actor(admin), employee.id(), Set.of(RoleCode.EMPLOYEE), METADATA);

        assertTrue(audit.events().isEmpty());
    }

    // ------------------------------------------------------------------ status

    @Test
    @DisplayName("locking revokes sessions; re-activating lifts a temporary lock-out; both audited")
    void status() {
        openSession(employee);

        assertEquals("LOCKED", service.changeStatus(actor(admin), employee.id(), UserStatus.LOCKED, METADATA).status());
        assertTrue(sessionsRevoked(employee));
        assertEquals(Map.of("before", "ACTIVE", "after", "LOCKED"), lastAudit().changes());

        User locked = users.findById(employee.id()).orElseThrow();
        locked.lockUntil(NOW.plusSeconds(900));
        users.save(locked);
        service.changeStatus(actor(admin), employee.id(), UserStatus.ACTIVE, METADATA);
        assertNull(users.findById(employee.id()).orElseThrow().lockedUntil());
    }

    @Test
    @DisplayName("unlocking an active user who is only temporarily locked out still counts as a change")
    void unlockTemporaryLockout() {
        User user = users.findById(employee.id()).orElseThrow();
        user.lockUntil(NOW.plusSeconds(900));
        users.save(user);

        service.changeStatus(actor(admin), employee.id(), UserStatus.ACTIVE, METADATA);

        assertNull(users.findById(employee.id()).orElseThrow().lockedUntil());
        assertEquals("USER_STATUS_CHANGED", lastAudit().action());
    }
}
