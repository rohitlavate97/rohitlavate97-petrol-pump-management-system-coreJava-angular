package com.petrolpump.enums;

/**
 * Fine-grained rights checked on routes. Roles are bundles of permissions
 * ({@link com.petrolpump.security.RolePermissions}); routes require a permission, never a role,
 * so changing what a role may do is one mapping change, not a hunt through controllers.
 *
 * <p>Each business module adds its own permissions in its own phase and migration. Names match
 * {@code permissions.code}; {@code RolePermissionsMigrationSyncTest} keeps code and SQL in sync.
 */
public enum Permission {
    /** View user accounts and their roles. */
    USER_READ,
    /** Change status (lock, unlock, disable) and non-privileged roles of user accounts. */
    USER_MANAGE,
    /** Grant or revoke the ADMIN and SUPER_ADMIN roles. */
    PRIVILEGED_ROLE_ASSIGN,
    /** Read the audit log. */
    AUDIT_READ,

    // ---- Fuel categories (Phase 9, V5)
    /** View fuel categories and current prices. */
    FUEL_READ,
    /** Create, edit, activate, re-price and delete fuel categories. */
    FUEL_MANAGE,
    /** View the price history of fuel categories. */
    FUEL_PRICE_HISTORY_READ,

    // ---- Fuel tanks (Phase 10A, V6)
    /** View fuel tanks, their stock and stock ledger. */
    TANK_READ,
    /** Create, edit, change the status of and delete fuel tanks. */
    TANK_MANAGE,
    /** Replace a tank's dip-to-volume calibration chart (Phase 10B, V7). */
    TANK_CALIBRATE,
    /** Record stock gains and losses found by dipping a tank (Phase 10C, V8). */
    STOCK_ADJUST,
    /** View dispensers and their nozzles (Phase 11A, V9). */
    DISPENSER_READ,
    /** Create, edit and delete dispensers and their nozzles (Phase 11A, V9). */
    DISPENSER_MANAGE,
    /** Put dispensers and nozzles into or out of service (Phase 11A, V9). */
    DISPENSER_STATUS,
    /** Open and close nozzle meter readings for a shift (Phase 11C, V11). */
    METER_READING_RECORD,
    /** View meter readings and shifts (Phase 11C, V11). */
    METER_READING_READ,
    /** Correct meter readings and review discrepancies (Phase 11C, V11). */
    METER_READING_REVIEW,

    // ---- Suppliers and purchase orders (Phase 12A, V13)
    /** View fuel suppliers. */
    SUPPLIER_READ,
    /** Register, update, change status and delete fuel suppliers. */
    SUPPLIER_MANAGE,
    /** View purchase orders and fuel deliveries. */
    PURCHASE_READ,
    /** Create, edit, submit and cancel purchase orders. */
    PURCHASE_ORDER_MANAGE,
    /** Receive fuel deliveries into tanks and record purchase invoices (Phase 12B, V14). */
    PURCHASE_RECEIVE,
    /** Update supplier payment status on fuel purchases (Phase 12B, V14). */
    PURCHASE_PAYMENT_MANAGE,

    // ---- Sales and payments (Phase 13A-13C, V15)
    /** Record fuel sales and split payments. */
    SALE_RECORD,
    /** View own fuel sales and printable receipts. */
    SALE_READ,
    /** View all fuel sales, customer purchase histories and daily summaries. */
    SALE_READ_ALL,
    /** Cancel completed fuel sales and reverse tank stock. */
    SALE_CANCEL
}
