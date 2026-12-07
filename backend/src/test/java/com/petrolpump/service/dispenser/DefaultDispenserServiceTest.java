package com.petrolpump.service.dispenser;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.dispenser.DispenserResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultDispenserServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T04:30:00Z");
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(9, "asha.k", Set.of(RoleCode.MANAGER));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");
    private static final LocalDate INSTALLED = LocalDate.of(2024, 5, 1);

    private InMemoryDispenserRepository dispensers;
    private RecordingAuditLogger audit;
    private DefaultDispenserService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        dispensers = new InMemoryDispenserRepository(clock);
        audit = new RecordingAuditLogger();
        service = new DefaultDispenserService(dispensers, TransactionOperations.passThrough(), audit);
    }

    private DispenserResponse create(String code, String serial) {
        return service.create(ADMIN, new DispenserRequests.Create(code, "Island " + code, "Tokheim", serial, INSTALLED), METADATA);
    }

    @Test
    @DisplayName("create: normalized, active, can dispense, audited")
    void create() {
        DispenserResponse d1 = service.create(ADMIN, new DispenserRequests.Create("d1", " Front island ", " Tokheim ",
                "tk-100", INSTALLED), METADATA);

        assertEquals("D1", d1.code());
        assertEquals("Front island", d1.name());
        assertEquals("Tokheim", d1.make());
        assertEquals("TK-100", d1.serialNumber());
        assertEquals(INSTALLED, d1.installedOn());
        assertEquals("ACTIVE", d1.status());
        assertTrue(d1.canDispense());
        assertEquals(NOW, d1.createdAt());
        AuditEvent event = audit.events().get(0);
        assertEquals("DISPENSER_CREATED", event.action());
        assertEquals(d1.id(), event.entityId());
        assertEquals(7L, event.actorUserId());
        assertEquals("TK-100", event.changes().get("serialNumber"));
        assertEquals("2024-05-01", event.changes().get("installedOn"));
    }

    @Test
    @DisplayName("optional fields may be absent; the audit leaves them out instead of failing on nulls")
    void minimal() {
        DispenserResponse d1 = service.create(ADMIN, new DispenserRequests.Create("D1", "Front", null, null, null), METADATA);

        assertNull(d1.make());
        assertNull(d1.serialNumber());
        assertNull(d1.installedOn());
        assertEquals(Map.of("code", "D1", "name", "Front"), audit.events().get(0).changes());
    }

    @Test
    @DisplayName("a taken code or serial number is a 409 naming the field, also when the case differs")
    void duplicates() {
        create("D1", "TK-100");

        DuplicateResourceException code = assertThrows(DuplicateResourceException.class, () -> create("d1", null));
        DuplicateResourceException serial = assertThrows(DuplicateResourceException.class, () -> create("D2", "tk-100"));

        assertTrue(code.getMessage().contains("code"), code.getMessage());
        assertTrue(serial.getMessage().contains("serialNumber"), serial.getMessage());
        assertEquals(1, audit.events().size());
        create("D2", null);
        create("D3", null);
    }

    @Test
    @DisplayName("a unique-index violation that slips past the pre-check (a race) is the same 409")
    void raceOnUniqueIndex() {
        InMemoryDispenserRepository racing = new InMemoryDispenserRepository(Clock.fixed(NOW, ZoneOffset.UTC)) {
            @Override
            public boolean existsByCode(String code, Long excludingId) {
                return false;   // the other transaction hasn't committed when we check
            }
        };
        DefaultDispenserService racy = new DefaultDispenserService(racing, TransactionOperations.passThrough(), audit);
        racy.create(ADMIN, new DispenserRequests.Create("D1", "Front", null, null, null), METADATA);

        assertThrows(DuplicateResourceException.class,
                () -> racy.create(ADMIN, new DispenserRequests.Create("D1", "Again", null, null, null), METADATA));
    }

    @Test
    @DisplayName("update replaces the details, may keep its own code, clears omitted optional fields and audits before/after")
    void update() {
        long id = create("D1", "TK-100").id();

        DispenserResponse updated = service.update(ADMIN, id, new DispenserRequests.Update("D1", "Rear island", null, null, null), METADATA);

        assertEquals("Rear island", updated.name());
        assertNull(updated.make());
        assertNull(updated.serialNumber());
        AuditEvent event = audit.events().get(1);
        assertEquals("DISPENSER_UPDATED", event.action());
        assertEquals("Island D1", ((Map<?, ?>) event.changes().get("before")).get("name"));
        assertEquals(Map.of("code", "D1", "name", "Rear island"), event.changes().get("after"));
        create("D2", "TK-100");   // the freed serial number can be reused
    }

    @Test
    @DisplayName("update to another dispenser's code is a 409 and changes nothing")
    void updateDuplicate() {
        create("D1", null);
        long d2 = create("D2", null).id();

        assertThrows(DuplicateResourceException.class,
                () -> service.update(ADMIN, d2, new DispenserRequests.Update("D1", "X", null, null, null), METADATA));
        assertEquals("D2", service.get(d2).code());
    }

    @Test
    @DisplayName("status: changed and audited; the same status again is a no-op; the response says whether it can dispense")
    void status() {
        long id = create("D1", null).id();

        DispenserResponse maintenance = service.changeStatus(MANAGER, id, DispenserStatus.MAINTENANCE, METADATA);
        service.changeStatus(MANAGER, id, DispenserStatus.MAINTENANCE, METADATA);

        assertEquals("MAINTENANCE", maintenance.status());
        assertFalse(maintenance.canDispense());
        assertEquals(2, audit.events().size(), "create + one status change");
        AuditEvent event = audit.events().get(1);
        assertEquals("DISPENSER_STATUS_CHANGED", event.action());
        assertEquals(Map.of("code", "D1", "before", "ACTIVE", "after", "MAINTENANCE"), event.changes());
        assertEquals(9L, event.actorUserId());
    }

    @Test
    @DisplayName("delete: soft, audited, then invisible and the code is free; a dispenser with live nozzles is RESOURCE_IN_USE")
    void delete() {
        long id = create("D1", "TK-1").id();

        service.delete(ADMIN, id, METADATA);

        assertThrows(ResourceNotFoundException.class, () -> service.get(id));
        assertEquals("DISPENSER_DELETED", audit.events().get(1).action());
        create("D1", "TK-1");

        InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(Clock.fixed(NOW, ZoneOffset.UTC));
        dispensers.inUseWhen(dispenserId -> !nozzles.findByDispenser(dispenserId).isEmpty());
        long fitted = create("D9", null).id();
        FuelNozzle nozzle = nozzles.save(new FuelNozzle(fitted, 1, 5, null));
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.delete(ADMIN, fitted, METADATA));
        assertEquals("RESOURCE_IN_USE", e.errorCode());
        assertTrue(dispensers.existsById(fitted));
        nozzles.deleteById(nozzle.id());
        service.delete(ADMIN, fitted, METADATA);
    }

    @Test
    @DisplayName("unknown ids are 404 for every operation")
    void notFound() {
        assertThrows(ResourceNotFoundException.class, () -> service.get(99));
        assertThrows(ResourceNotFoundException.class,
                () -> service.update(ADMIN, 99, new DispenserRequests.Update("D1", "X", null, null, null), METADATA));
        assertThrows(ResourceNotFoundException.class, () -> service.changeStatus(ADMIN, 99, DispenserStatus.INACTIVE, METADATA));
        assertThrows(ResourceNotFoundException.class, () -> service.delete(ADMIN, 99, METADATA));
        assertTrue(audit.events().isEmpty());
    }

    @Test
    @DisplayName("list filters and pages through the repository")
    void list() {
        create("D1", null);
        long d2 = create("D2", null).id();
        service.changeStatus(ADMIN, d2, DispenserStatus.INACTIVE, METADATA);
        PageRequest page = new PageRequest(0, 10, Sort.by(Sort.Order.asc("code")));

        assertEquals(List.of("D2"), service.list(DispenserStatus.INACTIVE, null, page).content().stream().map(DispenserResponse::code).toList());
        assertEquals(2, service.list(null, "island", page).totalElements());
    }

    @Test
    @DisplayName("an unrelated integrity violation is not disguised as a duplicate")
    void otherViolations() {
        InMemoryDispenserRepository failing = new InMemoryDispenserRepository(Clock.fixed(NOW, ZoneOffset.UTC)) {
            @Override
            public Dispenser save(Dispenser dispenser) {
                throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.CHECK, "dispensers_code_upper",
                        "check violated", null);
            }
        };
        DefaultDispenserService broken = new DefaultDispenserService(failing, TransactionOperations.passThrough(), audit);

        assertThrows(DataIntegrityViolationException.class,
                () -> broken.create(ADMIN, new DispenserRequests.Create("D1", "Front", null, null, null), METADATA));
    }
}
