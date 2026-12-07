package com.petrolpump.mapper;

import com.petrolpump.dto.PageResponse;
import com.petrolpump.entity.BaseEntity;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import com.petrolpump.repository.CrudRepository;
import com.petrolpump.repository.InMemoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A miniature module showing how the Phase 5 building blocks fit together, and the mapper
 * convention every feature follows:
 *
 * <ul>
 *   <li>one {@code XxxMapper} per feature: a final class with static, pure methods
 *       ({@code toEntity}, {@code applyUpdate}, {@code toResponse}) - no I/O, no validation,
 *       no lookups;</li>
 *   <li>request/response DTOs are records; the entity is a mutable {@link BaseEntity};</li>
 *   <li>lists and pages are mapped with {@code page.map(XxxMapper::toResponse)} and wrapped
 *       with {@link PageResponse#from}.</li>
 * </ul>
 */
class MapperConventionTest {

    // ---------------------------------------------------------------- the miniature module

    static final class Tank extends BaseEntity {
        String number;
        BigDecimal capacityLitres;

        Tank() {
        }

        Tank(Tank source) {
            super(source);
            number = source.number;
            capacityLitres = source.capacityLitres;
        }
    }

    record CreateTankRequest(String number, BigDecimal capacityLitres) {
    }

    record UpdateTankRequest(BigDecimal capacityLitres) {
    }

    record TankResponse(long id, String number, BigDecimal capacityLitres, Instant createdAt) {
    }

    static final class TankMapper {
        private TankMapper() {
        }

        static Tank toEntity(CreateTankRequest request) {
            Tank tank = new Tank();
            tank.number = request.number();
            tank.capacityLitres = request.capacityLitres();
            return tank;
        }

        static void applyUpdate(UpdateTankRequest request, Tank tank) {
            tank.capacityLitres = request.capacityLitres();
        }

        static TankResponse toResponse(Tank tank) {
            return new TankResponse(tank.id(), tank.number, tank.capacityLitres, tank.createdAt());
        }
    }

    /** Service: business flow over the repository interface; no HTTP types. */
    static final class TankService {
        static final SortFields SORT = SortFields.builder()
                .allow("number", "tank_number")
                .allow("capacityLitres", "capacity_litres")
                .defaultSort(Sort.by(Sort.Order.asc("number")))
                .build();

        private final CrudRepository<Tank, Long> repository;

        TankService(CrudRepository<Tank, Long> repository) {
            this.repository = repository;
        }

        TankResponse create(CreateTankRequest request) {
            return TankMapper.toResponse(repository.save(TankMapper.toEntity(request)));
        }

        TankResponse update(long id, UpdateTankRequest request) {
            Tank tank = repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Fuel tank", id));
            TankMapper.applyUpdate(request, tank);
            return TankMapper.toResponse(repository.save(tank));
        }

        PageResponse<TankResponse> list(PageRequest request) {
            Page<TankResponse> page = repository.findAll(request).map(TankMapper::toResponse);
            return PageResponse.from(page);
        }
    }

    // ---------------------------------------------------------------- the tests

    private static final Instant NOW = Instant.parse("2026-11-20T04:30:00Z");

    private TankService service;

    @BeforeEach
    void setUp() {
        service = new TankService(new InMemoryRepository<>("Fuel tank", Tank::new, Map.of(
                "number", InMemoryRepository.by((Tank t) -> t.number),
                "capacityLitres", InMemoryRepository.by((Tank t) -> t.capacityLitres)),
                Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    @DisplayName("create maps request -> entity -> response")
    void create() {
        TankResponse response = service.create(new CreateTankRequest("T1", new BigDecimal("20000.000")));

        assertEquals(new TankResponse(1, "T1", new BigDecimal("20000.000"), NOW), response);
    }

    @Test
    @DisplayName("update applies the request to the loaded entity; unknown ids are 404")
    void update() {
        long id = service.create(new CreateTankRequest("T1", new BigDecimal("20000"))).id();

        assertEquals(new BigDecimal("25000"), service.update(id, new UpdateTankRequest(new BigDecimal("25000"))).capacityLitres());
        assertThrows(ResourceNotFoundException.class, () -> service.update(99, new UpdateTankRequest(BigDecimal.ONE)));
    }

    @Test
    @DisplayName("list maps a page of entities into the API page envelope")
    void list() {
        service.create(new CreateTankRequest("T2", new BigDecimal("15000")));
        service.create(new CreateTankRequest("T1", new BigDecimal("20000")));
        service.create(new CreateTankRequest("T3", new BigDecimal("10000")));

        PageResponse<TankResponse> page = service.list(new PageRequest(0, 2, TankService.SORT.defaultSort()));

        assertEquals(List.of("T1", "T2"), page.items().stream().map(TankResponse::number).toList());
        assertEquals(3L, page.totalItems());
        assertEquals(2, page.totalPages());
        assertEquals(List.of("number,asc"), page.sort());
    }
}
