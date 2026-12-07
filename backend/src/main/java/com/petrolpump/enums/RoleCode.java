package com.petrolpump.enums;

/**
 * The five roles, seeded by {@code V2__identity_and_access.sql}. Names match {@code roles.code}
 * exactly; {@code RoleCodeTest} keeps the two in sync.
 */
public enum RoleCode {
    SUPER_ADMIN,
    ADMIN,
    MANAGER,
    EMPLOYEE,
    CUSTOMER
}
