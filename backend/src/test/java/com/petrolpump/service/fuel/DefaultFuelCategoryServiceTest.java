package com.petrolpump.service.fuel;

import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.dto.fuel.FuelCategoryResponse;
import com.petrolpump.dto.fuel.FuelPriceChangeResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.fuel.FuelPriceHistoryRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.fuel.InMemoryFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultFuelCategoryServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T04:30:00Z");
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");
    private static final PageRequest NEWEST_FIRST = new PageRequest(0, 20, FuelPriceHistoryRepository.SORT_FIELDS.defaultSort());

    private InMemoryFuelCategoryRepository categories;
    private InMemoryFuelPriceHistoryRepository history;
    private RecordingAuditLogger audit;
    private DefaultFuelCategoryService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        categories = new InMemoryFuelCategoryRepository(clock);
        history = new InMemoryFuelPriceHistoryRepository();
        audit = new RecordingAuditLogger();
        service = new DefaultFuelCategoryService(categories, history, TransactionOperations.passThrough(), audit, clock);
    }

    private FuelCategoryResponse petrol() {
        return service.create(ADMIN, new FuelCategoryRequests.Create("PETROL", "Petrol", "Regular unleaded", new BigDecimal("105.5")),
                METADATA);
    }

    private AuditEvent lastAudit() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("create stores the category, records the initial price in history and audits")
    void create() {
        FuelCategoryResponse petrol = petrol();

        assertEquals(new BigDecimal("105.50"), petrol.pricePerLitre());
        assertTrue(petrol.active());
        List<FuelPriceChangeResponse> changes = service.priceHistory(petrol.id(), NEWEST_FIRST).content();
        assertEquals(1, changes.size());
        assertNull(changes.get(0).oldPrice());
        assertEquals("Initial price", changes.get(0).reason());
        assertEquals(7L, changes.get(0).changedByUserId());
        assertEquals("FUEL_CATEGORY_CREATED", lastAudit().action());
    }

    @Test
    @DisplayName("duplicate code or name (any case) is a 409 naming the field")
    void duplicates() {
        petrol();

        DuplicateResourceException code = assertThrows(DuplicateResourceException.class, () -> service.create(ADMIN,
                new FuelCategoryRequests.Create("PETROL", "Other", null, BigDecimal.ONE), METADATA));
        DuplicateResourceException name = assertThrows(DuplicateResourceException.class, () -> service.create(ADMIN,
                new FuelCategoryRequests.Create("XP95", "PETROL", null, BigDecimal.ONE), METADATA));

        assertTrue(code.getMessage().contains("code 'PETROL'"), code.getMessage());
        assertTrue(name.getMessage().contains("name"), name.getMessage());
    }

    @Test
    @DisplayName("price change: old -> new with reason in history (newest first), audited; unchanged price is a 422")
    void changePrice() {
        long id = petrol().id();

        FuelCategoryResponse updated = service.changePrice(ADMIN, id, new FuelCategoryRequests.ChangePrice(
                new BigDecimal("106.2"), "OMC revision 1 Dec"), METADATA);

        assertEquals(new BigDecimal("106.20"), updated.pricePerLitre());
        FuelPriceChangeResponse latest = service.priceHistory(id, NEWEST_FIRST).content().get(0);
        assertEquals(new BigDecimal("105.50"), latest.oldPrice());
        assertEquals(new BigDecimal("106.20"), latest.newPrice());
        assertEquals("OMC revision 1 Dec", latest.reason());
        assertEquals(Map.of("oldPrice", new BigDecimal("105.50"), "newPrice", new BigDecimal("106.20"),
                "reason", "OMC revision 1 Dec"), lastAudit().changes());

        ValidationException same = assertThrows(ValidationException.class, () -> service.changePrice(ADMIN, id,
                new FuelCategoryRequests.ChangePrice(new BigDecimal("106.200"), "no-op"), METADATA));
        assertEquals("pricePerLitre", same.fieldErrors().get(0).field());
        assertEquals(2L, service.priceHistory(id, NEWEST_FIRST).totalElements());
    }

    @Test
    @DisplayName("update renames with uniqueness checks that ignore the category itself")
    void update() {
        long id = petrol().id();
        service.create(ADMIN, new FuelCategoryRequests.Create("DIESEL", "Diesel", null, new BigDecimal("92.35")), METADATA);

        FuelCategoryResponse renamed = service.update(ADMIN, id, new FuelCategoryRequests.Update("PETROL", "Petrol (E10)", null), METADATA);

        assertEquals("Petrol (E10)", renamed.name());
        assertThrows(DuplicateResourceException.class,
                () -> service.update(ADMIN, id, new FuelCategoryRequests.Update("DIESEL", "Petrol", null), METADATA));
    }

    @Test
    @DisplayName("status: deactivate and reactivate; repeating is a no-op without audit")
    void status() {
        long id = petrol().id();
        int before = audit.events().size();

        assertFalse(service.changeStatus(ADMIN, id, false, METADATA).active());
        service.changeStatus(ADMIN, id, false, METADATA);

        assertEquals(before + 1, audit.events().size());
        assertEquals("FUEL_CATEGORY_DEACTIVATED", lastAudit().action());
        assertTrue(service.changeStatus(ADMIN, id, true, METADATA).active());
    }

    @Test
    @DisplayName("delete is soft: gone from reads, code reusable; refused while in use")
    void delete() {
        long id = petrol().id();

        service.delete(ADMIN, id, METADATA);

        assertThrows(ResourceNotFoundException.class, () -> service.get(id));
        assertEquals("PETROL", petrol().code(), "the code is free again");

        InMemoryFuelCategoryRepository inUse = new InMemoryFuelCategoryRepository(Clock.systemUTC()) {
            @Override
            public boolean isInUse(long categoryId) {
                return true;
            }
        };
        long usedId = inUse.save(new FuelCategory("CNG", "CNG", null, new BigDecimal("76.00"))).id();
        BusinessRuleException refused = assertThrows(BusinessRuleException.class, () -> new DefaultFuelCategoryService(
                inUse, history, TransactionOperations.passThrough(), audit, Clock.systemUTC()).delete(ADMIN, usedId, METADATA));
        assertEquals("RESOURCE_IN_USE", refused.errorCode());
    }

    @Test
    @DisplayName("list filters; unknown ids are 404 everywhere")
    void listAndNotFound() {
        petrol();
        PageRequest byName = new PageRequest(0, 20, Sort.by(Sort.Order.asc("name")));

        assertEquals(1L, service.list(true, "pet", byName).totalElements());
        assertEquals(0L, service.list(false, null, byName).totalElements());
        assertThrows(ResourceNotFoundException.class, () -> service.priceHistory(99, NEWEST_FIRST));
        assertThrows(ResourceNotFoundException.class, () -> service.changePrice(ADMIN, 99,
                new FuelCategoryRequests.ChangePrice(BigDecimal.TEN, "x y"), METADATA));
    }
}
