package com.petrolpump.security;

import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Which permissions each role grants - the source of truth used on every request.
 *
 * <p>Kept in code rather than read from the database per request: authorization stays a pure,
 * fast function of the roles in the access token. The {@code role_permissions} table mirrors this
 * mapping (seeded by migrations) for reporting and administration screens;
 * {@code RolePermissionsMigrationSyncTest} fails if the two ever disagree.
 */
public final class RolePermissions {

    private static final Map<RoleCode, Set<Permission>> GRANTS;

    static {
        EnumMap<RoleCode, Set<Permission>> grants = new EnumMap<>(RoleCode.class);
        grants.put(RoleCode.SUPER_ADMIN, EnumSet.allOf(Permission.class));
        grants.put(RoleCode.ADMIN, EnumSet.of(Permission.USER_READ, Permission.USER_MANAGE, Permission.AUDIT_READ,
                Permission.FUEL_READ, Permission.FUEL_MANAGE, Permission.FUEL_PRICE_HISTORY_READ,
                Permission.TANK_READ, Permission.TANK_MANAGE, Permission.TANK_CALIBRATE, Permission.STOCK_ADJUST,
                Permission.DISPENSER_READ, Permission.DISPENSER_MANAGE, Permission.DISPENSER_STATUS,
                Permission.METER_READING_RECORD, Permission.METER_READING_READ, Permission.METER_READING_REVIEW,
                Permission.SUPPLIER_READ, Permission.SUPPLIER_MANAGE,
                Permission.PURCHASE_READ, Permission.PURCHASE_ORDER_MANAGE,
                Permission.PURCHASE_RECEIVE, Permission.PURCHASE_PAYMENT_MANAGE,
                Permission.SALE_RECORD, Permission.SALE_READ, Permission.SALE_READ_ALL, Permission.SALE_CANCEL));
        // Managers dip the tanks daily, maintain the charts and book the differences they find,
        // take faulty equipment out of service, and manage suppliers, orders, fuel deliveries and sales.
        grants.put(RoleCode.MANAGER, EnumSet.of(Permission.USER_READ,
                Permission.FUEL_READ, Permission.FUEL_PRICE_HISTORY_READ, Permission.TANK_READ, Permission.TANK_CALIBRATE,
                Permission.STOCK_ADJUST, Permission.DISPENSER_READ, Permission.DISPENSER_STATUS,
                Permission.METER_READING_RECORD, Permission.METER_READING_READ, Permission.METER_READING_REVIEW,
                Permission.SUPPLIER_READ, Permission.SUPPLIER_MANAGE,
                Permission.PURCHASE_READ, Permission.PURCHASE_ORDER_MANAGE, Permission.PURCHASE_RECEIVE,
                Permission.SALE_RECORD, Permission.SALE_READ, Permission.SALE_READ_ALL, Permission.SALE_CANCEL));
        // Employees need current prices at the pump, record shift meter readings and sell fuel.
        // Correcting a reading, viewing other attendants' sales and cancelling sales stay restricted.
        grants.put(RoleCode.EMPLOYEE, EnumSet.of(Permission.FUEL_READ, Permission.DISPENSER_READ,
                Permission.METER_READING_RECORD, Permission.METER_READING_READ,
                Permission.SALE_RECORD, Permission.SALE_READ));
        grants.put(RoleCode.CUSTOMER, EnumSet.noneOf(Permission.class));
        // Every role must be mapped explicitly - a missing entry would silently grant nothing.
        if (grants.size() != RoleCode.values().length) {
            throw new ExceptionInInitializerError("RolePermissions must map every RoleCode");
        }
        grants.replaceAll((role, permissions) -> Collections.unmodifiableSet(permissions));
        GRANTS = Collections.unmodifiableMap(grants);
    }

    private RolePermissions() {
        throw new AssertionError("Utility class");
    }

    public static Set<Permission> of(RoleCode role) {
        return GRANTS.get(role);
    }

    /** The union of the permissions of all the given roles. */
    public static Set<Permission> of(Collection<RoleCode> roles) {
        EnumSet<Permission> permissions = EnumSet.noneOf(Permission.class);
        for (RoleCode role : roles) {
            permissions.addAll(GRANTS.get(role));
        }
        return Collections.unmodifiableSet(permissions);
    }

    /** The whole mapping, for the migration sync test and documentation. */
    public static Map<RoleCode, Set<Permission>> all() {
        return GRANTS;
    }
}
