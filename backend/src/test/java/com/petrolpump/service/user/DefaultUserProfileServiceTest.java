package com.petrolpump.service.user;

import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DefaultUserProfileServiceTest {

    private InMemoryUserRepository users;
    private DefaultUserProfileService service;
    private AuthenticatedUser principal;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserRepository(Clock.systemUTC());
        User asha = new User("asha.k", "asha@example.in", "$2a$04$hash", "Asha Kulkarni");
        asha.grant(RoleCode.EMPLOYEE);
        long id = users.save(asha).id();
        principal = new AuthenticatedUser(id, "asha.k", Set.of(RoleCode.EMPLOYEE));
        service = new DefaultUserProfileService(users);
    }

    @Test
    @DisplayName("returns the current profile from the database")
    void currentUser() {
        User stored = users.findById(principal.userId()).orElseThrow();
        stored.changeFullName("Asha K. Kulkarni");   // changed after the token was issued
        users.save(stored);

        assertEquals("Asha K. Kulkarni", service.currentUser(principal).user().fullName());
        assertEquals(List.of("EMPLOYEE"), service.currentUser(principal).user().roles());
        assertEquals(List.of("FUEL_READ", "DISPENSER_READ", "METER_READING_RECORD", "METER_READING_READ",
                        "SALE_RECORD", "SALE_READ"),
                service.currentUser(principal).permissions());
    }

    @Test
    @DisplayName("a disabled, admin-locked or deleted account is rejected although its token is still valid")
    void inactiveAccounts() {
        for (UserStatus status : new UserStatus[] {UserStatus.DISABLED, UserStatus.LOCKED}) {
            User user = users.findById(principal.userId()).orElseThrow();
            user.changeStatus(status);
            users.save(user);

            assertThrows(UnauthenticatedException.class, () -> service.currentUser(principal), status.name());
        }
        users.deleteById(principal.userId());
        assertThrows(UnauthenticatedException.class, () -> service.currentUser(principal));
    }

    @Test
    @DisplayName("permissions follow the account's current roles in the database, not the token's")
    void permissionsFromCurrentRoles() {
        User stored = users.findById(principal.userId()).orElseThrow();
        stored.grant(RoleCode.ADMIN);   // promoted after the token was issued
        users.save(stored);

        assertEquals(List.of("USER_READ", "USER_MANAGE", "AUDIT_READ", "FUEL_READ", "FUEL_MANAGE", "FUEL_PRICE_HISTORY_READ",
                        "TANK_READ", "TANK_MANAGE", "TANK_CALIBRATE", "STOCK_ADJUST",
                        "DISPENSER_READ", "DISPENSER_MANAGE", "DISPENSER_STATUS",
                        "METER_READING_RECORD", "METER_READING_READ", "METER_READING_REVIEW",
                        "SUPPLIER_READ", "SUPPLIER_MANAGE", "PURCHASE_READ", "PURCHASE_ORDER_MANAGE",
                        "PURCHASE_RECEIVE", "PURCHASE_PAYMENT_MANAGE",
                        "SALE_RECORD", "SALE_READ", "SALE_READ_ALL", "SALE_CANCEL"),
                service.currentUser(principal).permissions());
    }
}
