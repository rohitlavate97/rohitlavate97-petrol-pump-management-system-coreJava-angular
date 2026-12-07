package com.petrolpump.entity;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A registered or walk-in petrol pump customer (table {@code customers}).
 *
 * <p>Phone numbers are validated as Indian 10-digit mobiles ({@code [6-9]\d{9}}), emails are
 * stored lower-case, and vehicle registration numbers are normalized upper-case.
 */
public final class Customer extends BaseEntity {

    private static final Pattern INDIAN_MOBILE = Pattern.compile("[6-9]\\d{9}");

    private final Long userId;
    private String name;
    private final String phone;
    private String email;
    private String vehicleNumber;

    public Customer(Long userId, String name, String phone, String email, String vehicleNumber) {
        this.userId = userId;
        this.name = cleanName(name);
        this.phone = normalizePhone(phone);
        this.email = normalizeEmail(email);
        this.vehicleNumber = normalizeVehicleNumber(vehicleNumber);
    }

    public Customer(Customer source) {
        super(source);
        this.userId = source.userId;
        this.name = source.name;
        this.phone = source.phone;
        this.email = source.email;
        this.vehicleNumber = source.vehicleNumber;
    }

    public void updateDetails(String name, String email, String vehicleNumber) {
        if (name != null && !name.isBlank()) {
            this.name = cleanName(name);
        }
        if (email != null) {
            this.email = normalizeEmail(email);
        }
        if (vehicleNumber != null) {
            this.vehicleNumber = normalizeVehicleNumber(vehicleNumber);
        }
    }

    public static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("customer phone must not be blank");
        }
        String normalized = phone.strip();
        if (!INDIAN_MOBILE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("customer phone must be a 10-digit Indian mobile number");
        }
        return normalized;
    }

    public static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public static String normalizeVehicleNumber(String vehicleNumber) {
        if (vehicleNumber == null || vehicleNumber.isBlank()) {
            return null;
        }
        String normalized = vehicleNumber.strip().toUpperCase(Locale.ROOT);
        if (normalized.length() > 20) {
            throw new IllegalArgumentException("vehicleNumber must not exceed 20 characters");
        }
        return normalized;
    }

    private static String cleanName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("customer name must not be blank");
        }
        String stripped = name.strip();
        if (stripped.length() > 100) {
            throw new IllegalArgumentException("customer name must not exceed 100 characters");
        }
        return stripped;
    }

    public Long userId() {
        return userId;
    }

    public String name() {
        return name;
    }

    public String phone() {
        return phone;
    }

    public String email() {
        return email;
    }

    public String vehicleNumber() {
        return vehicleNumber;
    }
}
