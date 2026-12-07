package com.petrolpump.entity;

import com.petrolpump.enums.DispenserStatus;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;

/**
 * A fuel dispenser on the forecourt (table {@code dispensers}); its nozzles follow in Phase 11B.
 *
 * <p>Identifiers are normalized here, once: the code and serial number are trimmed and upper-cased
 * (the database checks it), optional text that is blank becomes {@code null}.
 */
public final class Dispenser extends BaseEntity {

    private String code;
    private String name;
    private String make;
    private String serialNumber;
    private LocalDate installedOn;
    private DispenserStatus status = DispenserStatus.ACTIVE;

    public Dispenser(String code, String name, String make, String serialNumber, LocalDate installedOn) {
        changeDetails(code, name, make, serialNumber, installedOn);
    }

    public Dispenser(Dispenser source) {
        super(source);
        this.code = source.code;
        this.name = source.name;
        this.make = source.make;
        this.serialNumber = source.serialNumber;
        this.installedOn = source.installedOn;
        this.status = source.status;
    }

    public static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("dispenser code must not be blank");
        }
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /** {@code null} or blank means "no serial number on record". */
    public static String normalizeSerialNumber(String serialNumber) {
        return serialNumber == null || serialNumber.isBlank() ? null : serialNumber.strip().toUpperCase(Locale.ROOT);
    }

    /** Replaces everything but the status (PUT semantics). */
    public void changeDetails(String code, String name, String make, String serialNumber, LocalDate installedOn) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("dispenser name must not be blank");
        }
        this.code = normalizeCode(code);
        this.name = name.strip();
        this.make = make == null || make.isBlank() ? null : make.strip();
        this.serialNumber = normalizeSerialNumber(serialNumber);
        this.installedOn = installedOn;
    }

    public void changeStatus(DispenserStatus newStatus) {
        this.status = Objects.requireNonNull(newStatus, "newStatus");
    }

    /** Whether sales may be recorded here - a question for the status, not for its name. */
    public boolean canDispense() {
        return status.canDispense();
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public String make() {
        return make;
    }

    public String serialNumber() {
        return serialNumber;
    }

    public LocalDate installedOn() {
        return installedOn;
    }

    public DispenserStatus status() {
        return status;
    }
}
