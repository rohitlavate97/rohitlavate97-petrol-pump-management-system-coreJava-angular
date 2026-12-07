package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.dto.purchasing.SupplierResponse;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.InMemorySupplierRepository;
import com.petrolpump.repository.purchasing.SupplierRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultSupplierServiceTest {

    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "127.0.0.1", "test");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, SupplierRepository.SORT_FIELDS.defaultSort());

    private AtomicBoolean inUse;
    private RecordingAuditLogger audit;
    private DefaultSupplierService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-07T06:00:00Z"), ZoneOffset.UTC);
        inUse = new AtomicBoolean(false);
        InMemorySupplierRepository repo = new InMemorySupplierRepository(clock).inUseWhen(id -> inUse.get());
        audit = new RecordingAuditLogger();
        service = new DefaultSupplierService(repo, TransactionOperations.passThrough(), audit);
    }

    private AuditEvent lastEvent() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("create, update, status change and duplicate code/GSTIN checks are audited")
    void crudAndDuplicates() {
        SupplierResponse created = service.create(MANAGER, new SupplierRequests.Create(
                "IOCL", "Indian Oil", "27AAPFU0939F1ZV", "Amit", "9876543210", "AMIT@IOCL.IN", "Mumbai"), METADATA);

        assertEquals("IOCL", created.code());
        assertEquals("amit@iocl.in", created.email());
        assertEquals("ACTIVE", created.status());
        assertEquals("SUPPLIER_CREATED", lastEvent().action());

        assertTrue(assertThrows(DuplicateResourceException.class, () -> service.create(MANAGER,
                new SupplierRequests.Create("IOCL", "Other", null, null, null, null, null), METADATA))
                .getMessage().contains("code"));
        assertTrue(assertThrows(DuplicateResourceException.class, () -> service.create(MANAGER,
                new SupplierRequests.Create("BPCL", "Bharat", "27AAPFU0939F1ZV", null, null, null, null), METADATA))
                .getMessage().contains("gstin"));

        SupplierResponse updated = service.update(MANAGER, created.id(), new SupplierRequests.Update(
                "IOCL_WEST", "Indian Oil West", null, null, null, null, null), METADATA);
        assertEquals("IOCL_WEST", updated.code());
        assertEquals("SUPPLIER_UPDATED", lastEvent().action());

        int beforeStatus = audit.events().size();
        assertEquals("INACTIVE", service.changeStatus(MANAGER, created.id(), SupplierStatus.INACTIVE, METADATA).status());
        service.changeStatus(MANAGER, created.id(), SupplierStatus.INACTIVE, METADATA);
        assertEquals(beforeStatus + 1, audit.events().size());
        assertEquals(1, service.list(SupplierStatus.INACTIVE, "west", DEFAULT).content().size());
    }

    @Test
    @DisplayName("delete blocks while supplier has open purchase orders and frees code once clear")
    void deleteAndInUse() {
        long id = service.create(MANAGER, new SupplierRequests.Create(
                "HPCL", "Hindustan Petroleum", null, null, null, null, null), METADATA).id();

        inUse.set(true);
        assertEquals("RESOURCE_IN_USE", assertThrows(BusinessRuleException.class,
                () -> service.delete(MANAGER, id, METADATA)).errorCode());

        inUse.set(false);
        service.delete(MANAGER, id, METADATA);
        assertEquals("SUPPLIER_DELETED", lastEvent().action());
        assertThrows(ResourceNotFoundException.class, () -> service.get(id));
    }
}
