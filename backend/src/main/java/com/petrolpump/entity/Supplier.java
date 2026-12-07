package com.petrolpump.entity;

import com.petrolpump.enums.SupplierStatus;

import java.util.Locale;
import java.util.Objects;

/**
 * A fuel supplier (table {@code suppliers}).
 *
 * <p>Identifiers are normalized once here: {@code code} and {@code gstin} are upper-cased (matching
 * the database check constraints), {@code email} is lower-cased, and blank optional text becomes
 * {@code null}.
 */
public final class Supplier extends BaseEntity {

    private String code;
    private String name;
    private String gstin;
    private String contactPerson;
    private String phone;
    private String email;
    private String address;
    private SupplierStatus status = SupplierStatus.ACTIVE;

    public Supplier(String code, String name, String gstin, String contactPerson, String phone, String email, String address) {
        changeDetails(code, name, gstin, contactPerson, phone, email, address);
    }

    public Supplier(Supplier source) {
        super(source);
        this.code = source.code;
        this.name = source.name;
        this.gstin = source.gstin;
        this.contactPerson = source.contactPerson;
        this.phone = source.phone;
        this.email = source.email;
        this.address = source.address;
        this.status = source.status;
    }

    public static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("supplier code must not be blank");
        }
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /** {@code null} or blank means "no GSTIN on record". */
    public static String normalizeGstin(String gstin) {
        return gstin == null || gstin.isBlank() ? null : gstin.strip().toUpperCase(Locale.ROOT);
    }

    public static String normalizeEmail(String email) {
        return email == null || email.isBlank() ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    private static String normalizeOptional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /** Replaces every detail except operational status (PUT semantics). */
    public void changeDetails(String code, String name, String gstin, String contactPerson, String phone, String email,
                              String address) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("supplier name must not be blank");
        }
        this.code = normalizeCode(code);
        this.name = name.strip();
        this.gstin = normalizeGstin(gstin);
        this.contactPerson = normalizeOptional(contactPerson);
        this.phone = normalizeOptional(phone);
        this.email = normalizeEmail(email);
        this.address = normalizeOptional(address);
    }

    public void changeStatus(SupplierStatus newStatus) {
        this.status = Objects.requireNonNull(newStatus, "newStatus");
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public String gstin() {
        return gstin;
    }

    public String contactPerson() {
        return contactPerson;
    }

    public String phone() {
        return phone;
    }

    public String email() {
        return email;
    }

    public String address() {
        return address;
    }

    public SupplierStatus status() {
        return status;
    }
}
