package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.dto.purchasing.SupplierResponse;
import com.petrolpump.entity.Supplier;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.mapper.SupplierMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.SupplierRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Default {@link SupplierService}. */
public final class DefaultSupplierService implements SupplierService {

    private final SupplierRepository suppliers;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;

    public DefaultSupplierService(SupplierRepository suppliers, TransactionOperations transactions, AuditLogger auditLogger) {
        this.suppliers = Objects.requireNonNull(suppliers, "suppliers");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
    }

    @Override
    public Page<SupplierResponse> list(SupplierStatus status, String term, PageRequest request) {
        return suppliers.search(status, term, request).map(SupplierMapper::toResponse);
    }

    @Override
    public SupplierResponse get(long id) {
        return SupplierMapper.toResponse(suppliers.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Override
    public SupplierResponse create(AuthenticatedUser actor, SupplierRequests.Create request, RequestMetadata metadata) {
        com.petrolpump.entity.Supplier supplier = new com.petrolpump.entity.Supplier(request.code(), request.name(),
                request.gstin(), request.contactPerson(), request.phone(), request.email(), request.address());
        requireUnique(supplier, null);
        return transactions.inTransaction(() -> {
            com.petrolpump.entity.Supplier saved = mapUniqueViolation(supplier, () -> suppliers.save(supplier));
            auditLogger.record(new AuditEvent("SUPPLIER_CREATED", "Supplier", saved.id(), actor.userId(),
                    snapshot(saved), metadata));
            return SupplierMapper.toResponse(saved);
        });
    }

    @Override
    public SupplierResponse update(AuthenticatedUser actor, long id, SupplierRequests.Update request, RequestMetadata metadata) {
        return transactions.inTransaction(() -> {
            com.petrolpump.entity.Supplier supplier = suppliers.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            Map<String, Object> before = snapshot(supplier);
            supplier.changeDetails(request.code(), request.name(), request.gstin(), request.contactPerson(), request.phone(),
                    request.email(), request.address());
            requireUnique(supplier, id);
            com.petrolpump.entity.Supplier saved = mapUniqueViolation(supplier, () -> suppliers.save(supplier));
            auditLogger.record(new AuditEvent("SUPPLIER_UPDATED", "Supplier", id, actor.userId(),
                    Map.of("before", before, "after", snapshot(saved)), metadata));
            return SupplierMapper.toResponse(saved);
        });
    }

    @Override
    public SupplierResponse changeStatus(AuthenticatedUser actor, long id, SupplierStatus status, RequestMetadata metadata) {
        Objects.requireNonNull(status, "status");
        return transactions.inTransaction(() -> {
            com.petrolpump.entity.Supplier supplier = suppliers.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            if (supplier.status() == status) {
                return SupplierMapper.toResponse(supplier);
            }
            SupplierStatus before = supplier.status();
            supplier.changeStatus(status);
            com.petrolpump.entity.Supplier saved = suppliers.save(supplier);
            auditLogger.record(new AuditEvent("SUPPLIER_STATUS_CHANGED", "Supplier", id, actor.userId(),
                    Map.of("code", saved.code(), "before", before.name(), "after", status.name()), metadata));
            return SupplierMapper.toResponse(saved);
        });
    }

    @Override
    public void delete(AuthenticatedUser actor, long id, RequestMetadata metadata) {
        transactions.runInTransaction(() -> {
            com.petrolpump.entity.Supplier supplier = suppliers.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            if (suppliers.isInUse(id)) {
                throw new BusinessRuleException("RESOURCE_IN_USE", "Supplier " + supplier.code()
                        + " has open purchase orders; cancel or receive them first, or deactivate the supplier");
            }
            suppliers.deleteById(id);
            auditLogger.record(new AuditEvent("SUPPLIER_DELETED", "Supplier", id, actor.userId(),
                    Map.of("code", supplier.code()), metadata));
        });
    }

    private void requireUnique(com.petrolpump.entity.Supplier supplier, Long excludingId) {
        if (suppliers.existsByCode(supplier.code(), excludingId)) {
            throw new DuplicateResourceException("Supplier", "code", supplier.code());
        }
        if (suppliers.existsByGstin(supplier.gstin(), excludingId)) {
            throw new DuplicateResourceException("Supplier", "gstin", supplier.gstin());
        }
    }

    private static <T> T mapUniqueViolation(com.petrolpump.entity.Supplier supplier,
                                            java.util.function.Supplier<T> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE) {
                if ("suppliers_code_key".equals(e.constraint())) {
                    throw new DuplicateResourceException("Supplier", "code", supplier.code());
                }
                if ("suppliers_gstin_key".equals(e.constraint())) {
                    throw new DuplicateResourceException("Supplier", "gstin", supplier.gstin());
                }
            }
            throw e;
        }
    }

    private static Map<String, Object> snapshot(com.petrolpump.entity.Supplier supplier) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("code", supplier.code());
        values.put("name", supplier.name());
        if (supplier.gstin() != null) {
            values.put("gstin", supplier.gstin());
        }
        if (supplier.contactPerson() != null) {
            values.put("contactPerson", supplier.contactPerson());
        }
        if (supplier.phone() != null) {
            values.put("phone", supplier.phone());
        }
        if (supplier.email() != null) {
            values.put("email", supplier.email());
        }
        return values;
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("Supplier", id);
    }
}
