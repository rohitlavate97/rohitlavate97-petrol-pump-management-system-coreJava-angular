package com.petrolpump.security;

import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RolePermissionsTest {

    @Test
    @DisplayName("every role is mapped; SUPER_ADMIN has every permission")
    void complete() {
        assertEquals(EnumSet.allOf(RoleCode.class), RolePermissions.all().keySet());
        assertEquals(EnumSet.allOf(Permission.class), RolePermissions.of(RoleCode.SUPER_ADMIN));
    }

    @Test
    @DisplayName("only SUPER_ADMIN may assign privileged roles; customers and employees have no admin rights")
    void boundaries() {
        for (RoleCode role : RoleCode.values()) {
            assertEquals(role == RoleCode.SUPER_ADMIN, RolePermissions.of(role).contains(Permission.PRIVILEGED_ROLE_ASSIGN), role.name());
        }
        assertTrue(RolePermissions.of(RoleCode.CUSTOMER).isEmpty());
        assertEquals(Set.of(Permission.FUEL_READ, Permission.DISPENSER_READ, Permission.METER_READING_RECORD,
                Permission.METER_READING_READ, Permission.SALE_RECORD, Permission.SALE_READ), RolePermissions.of(RoleCode.EMPLOYEE));
        assertEquals(Set.of(Permission.USER_READ, Permission.FUEL_READ, Permission.FUEL_PRICE_HISTORY_READ, Permission.TANK_READ,
                Permission.TANK_CALIBRATE, Permission.STOCK_ADJUST, Permission.DISPENSER_READ, Permission.DISPENSER_STATUS,
                Permission.METER_READING_RECORD, Permission.METER_READING_READ, Permission.METER_READING_REVIEW,
                Permission.SUPPLIER_READ, Permission.SUPPLIER_MANAGE, Permission.PURCHASE_READ,
                Permission.PURCHASE_ORDER_MANAGE, Permission.PURCHASE_RECEIVE,
                Permission.SALE_RECORD, Permission.SALE_READ, Permission.SALE_READ_ALL, Permission.SALE_CANCEL),
                RolePermissions.of(RoleCode.MANAGER));
        assertFalse(RolePermissions.of(RoleCode.MANAGER).contains(Permission.TANK_MANAGE), "managers don't create or delete tanks");
        assertFalse(RolePermissions.of(RoleCode.EMPLOYEE).contains(Permission.TANK_READ), "employees have no tank access");
        assertFalse(RolePermissions.of(RoleCode.EMPLOYEE).contains(Permission.STOCK_ADJUST), "employees can't move stock by hand");
        assertFalse(RolePermissions.of(RoleCode.MANAGER).contains(Permission.DISPENSER_MANAGE), "managers don't create or delete equipment");
        assertFalse(RolePermissions.of(RoleCode.EMPLOYEE).contains(Permission.METER_READING_REVIEW), "attendants don't correct readings");
        assertFalse(RolePermissions.of(RoleCode.EMPLOYEE).contains(Permission.SUPPLIER_READ), "employees have no supplier access");
        assertFalse(RolePermissions.of(RoleCode.EMPLOYEE).contains(Permission.SALE_CANCEL), "attendants cannot cancel sales");
        assertFalse(RolePermissions.of(RoleCode.EMPLOYEE).contains(Permission.SALE_READ_ALL), "attendants see only own sales");
        assertFalse(RolePermissions.of(RoleCode.MANAGER).contains(Permission.PURCHASE_PAYMENT_MANAGE), "only admins mark supplier payments");
        assertFalse(RolePermissions.of(RoleCode.MANAGER).contains(Permission.FUEL_MANAGE), "managers don't re-price");
    }

    @Test
    @DisplayName("several roles combine as a union")
    void union() {
        assertEquals(EnumSet.of(Permission.USER_READ, Permission.FUEL_READ, Permission.FUEL_PRICE_HISTORY_READ, Permission.TANK_READ,
                Permission.TANK_CALIBRATE, Permission.STOCK_ADJUST, Permission.DISPENSER_READ, Permission.DISPENSER_STATUS,
                Permission.METER_READING_RECORD, Permission.METER_READING_READ, Permission.METER_READING_REVIEW,
                Permission.SUPPLIER_READ, Permission.SUPPLIER_MANAGE, Permission.PURCHASE_READ,
                Permission.PURCHASE_ORDER_MANAGE, Permission.PURCHASE_RECEIVE,
                Permission.SALE_RECORD, Permission.SALE_READ, Permission.SALE_READ_ALL, Permission.SALE_CANCEL),
                RolePermissions.of(List.of(RoleCode.MANAGER, RoleCode.EMPLOYEE)));
        assertTrue(RolePermissions.of(List.of()).isEmpty());
    }

    @Test
    @DisplayName("the mapping cannot be modified at runtime")
    void immutable() {
        assertThrows(UnsupportedOperationException.class, () -> RolePermissions.of(RoleCode.ADMIN).add(Permission.PRIVILEGED_ROLE_ASSIGN));
        assertThrows(UnsupportedOperationException.class, () -> RolePermissions.all().clear());
    }

    @Test
    @DisplayName("a principal's permissions follow from its roles")
    void principal() {
        AuthenticatedUser manager = new AuthenticatedUser(1, "m", Set.of(RoleCode.MANAGER));

        assertTrue(manager.hasPermission(Permission.USER_READ));
        assertFalse(manager.hasPermission(Permission.USER_MANAGE));
    }
}
