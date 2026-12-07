package com.petrolpump.service.dispenser;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.dispenser.DispenserResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.mapper.DispenserMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.DispenserRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Default {@link DispenserService}.
 *
 * <p>Uniqueness is checked up front for a clear 409, and the unique indexes are the real guard: a
 * concurrent insert that slips past the check fails on the index and is mapped to the same 409.
 * Edits, status changes and deletes lock the row, so they serialize with each other and (from
 * Phase 11B) with nozzles being fitted.
 */
public final class DefaultDispenserService implements DispenserService {

    private final DispenserRepository dispensers;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;

    public DefaultDispenserService(DispenserRepository dispensers, TransactionOperations transactions, AuditLogger auditLogger) {
        this.dispensers = Objects.requireNonNull(dispensers, "dispensers");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
    }

    @Override
    public Page<DispenserResponse> list(DispenserStatus status, String term, PageRequest request) {
        return dispensers.search(status, term, request).map(DispenserMapper::toResponse);
    }

    @Override
    public DispenserResponse get(long id) {
        return DispenserMapper.toResponse(dispensers.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Override
    public DispenserResponse create(AuthenticatedUser actor, DispenserRequests.Create request, RequestMetadata metadata) {
        Dispenser dispenser = new Dispenser(request.code(), request.name(), request.make(), request.serialNumber(), request.installedOn());
        requireUnique(dispenser, null);
        return transactions.inTransaction(() -> {
            Dispenser saved = mapUniqueViolation(dispenser, () -> dispensers.save(dispenser));
            auditLogger.record(new AuditEvent("DISPENSER_CREATED", "Dispenser", saved.id(), actor.userId(), snapshot(saved), metadata));
            return DispenserMapper.toResponse(saved);
        });
    }

    @Override
    public DispenserResponse update(AuthenticatedUser actor, long id, DispenserRequests.Update request, RequestMetadata metadata) {
        return transactions.inTransaction(() -> {
            Dispenser dispenser = dispensers.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            Map<String, Object> before = snapshot(dispenser);
            dispenser.changeDetails(request.code(), request.name(), request.make(), request.serialNumber(), request.installedOn());
            requireUnique(dispenser, id);
            Dispenser saved = mapUniqueViolation(dispenser, () -> dispensers.save(dispenser));
            auditLogger.record(new AuditEvent("DISPENSER_UPDATED", "Dispenser", id, actor.userId(),
                    Map.of("before", before, "after", snapshot(saved)), metadata));
            return DispenserMapper.toResponse(saved);
        });
    }

    @Override
    public DispenserResponse changeStatus(AuthenticatedUser actor, long id, DispenserStatus status, RequestMetadata metadata) {
        Objects.requireNonNull(status, "status");
        return transactions.inTransaction(() -> {
            Dispenser dispenser = dispensers.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            if (dispenser.status() == status) {
                return DispenserMapper.toResponse(dispenser);
            }
            DispenserStatus before = dispenser.status();
            dispenser.changeStatus(status);
            Dispenser saved = dispensers.save(dispenser);
            auditLogger.record(new AuditEvent("DISPENSER_STATUS_CHANGED", "Dispenser", id, actor.userId(),
                    Map.of("code", saved.code(), "before", before.name(), "after", status.name()), metadata));
            return DispenserMapper.toResponse(saved);
        });
    }

    @Override
    public void delete(AuthenticatedUser actor, long id, RequestMetadata metadata) {
        transactions.runInTransaction(() -> {
            Dispenser dispenser = dispensers.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            if (dispensers.isInUse(id)) {
                throw new BusinessRuleException("RESOURCE_IN_USE", "Dispenser " + dispenser.code()
                        + " still has nozzles; remove them first");
            }
            dispensers.deleteById(id);
            auditLogger.record(new AuditEvent("DISPENSER_DELETED", "Dispenser", id, actor.userId(),
                    Map.of("code", dispenser.code()), metadata));
        });
    }

    private void requireUnique(Dispenser dispenser, Long excludingId) {
        if (dispensers.existsByCode(dispenser.code(), excludingId)) {
            throw new DuplicateResourceException("Dispenser", "code", dispenser.code());
        }
        if (dispensers.existsBySerialNumber(dispenser.serialNumber(), excludingId)) {
            throw new DuplicateResourceException("Dispenser", "serialNumber", dispenser.serialNumber());
        }
    }

    /** The race the pre-check can't close: map the index violation to the same 409. */
    private static <T> T mapUniqueViolation(Dispenser dispenser, Supplier<T> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE) {
                if ("dispensers_code_key".equals(e.constraint())) {
                    throw new DuplicateResourceException("Dispenser", "code", dispenser.code());
                }
                if ("dispensers_serial_number_key".equals(e.constraint())) {
                    throw new DuplicateResourceException("Dispenser", "serialNumber", dispenser.serialNumber());
                }
            }
            throw e;
        }
    }

    /** Audit details. Absent optional fields are left out: audit maps hold no nulls (AuditEvent copies with Map.copyOf). */
    private static Map<String, Object> snapshot(Dispenser dispenser) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("code", dispenser.code());
        values.put("name", dispenser.name());
        if (dispenser.make() != null) {
            values.put("make", dispenser.make());
        }
        if (dispenser.serialNumber() != null) {
            values.put("serialNumber", dispenser.serialNumber());
        }
        if (dispenser.installedOn() != null) {
            values.put("installedOn", dispenser.installedOn().toString());
        }
        return values;
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("Dispenser", id);
    }
}
