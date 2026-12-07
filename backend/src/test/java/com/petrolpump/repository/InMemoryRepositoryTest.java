package com.petrolpump.repository;

import com.petrolpump.entity.BaseEntity;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryRepositoryTest {

    /** Minimal entity for the tests, with the copy constructor the repository needs. */
    static final class Tank extends BaseEntity {
        String number;
        BigDecimal capacityLitres;

        Tank(String number, String capacityLitres) {
            this.number = number;
            this.capacityLitres = capacityLitres == null ? null : new BigDecimal(capacityLitres);
        }

        Tank(Tank source) {
            super(source);
            this.number = source.number;
            this.capacityLitres = source.capacityLitres;
        }
    }

    private static final Instant T0 = Instant.parse("2026-11-20T04:30:00Z");

    private InMemoryRepository<Tank> repository;

    @BeforeEach
    void setUp() {
        repository = new InMemoryRepository<>("Fuel tank", Tank::new, Map.of(
                "number", InMemoryRepository.by((Tank t) -> t.number),
                "capacityLitres", InMemoryRepository.by((Tank t) -> t.capacityLitres)),
                Clock.fixed(T0, ZoneOffset.UTC));
    }

    private Tank save(String number, String capacity) {
        return repository.save(new Tank(number, capacity));
    }

    @Test
    @DisplayName("insert assigns increasing ids and creation timestamps")
    void insert() {
        Tank first = save("T1", "20000");
        Tank second = save("T2", "15000");

        assertEquals(1L, first.id());
        assertEquals(2L, second.id());
        assertEquals(T0, first.createdAt());
        assertEquals(2L, repository.count());
    }

    @Test
    @DisplayName("entities are copied in and out: outside mutation does not leak into the store")
    void copies() {
        Tank tank = save("T1", "20000");
        tank.number = "changed-but-not-saved";
        Tank loaded = repository.findById(tank.id()).orElseThrow();
        loaded.number = "also-not-saved";

        assertEquals("T1", repository.findById(tank.id()).orElseThrow().number);
        assertNotSame(loaded, repository.findById(tank.id()).orElseThrow());
        assertEquals(tank, loaded);   // same identity (class + id), different objects
    }

    @Test
    @DisplayName("update stores the new state; updating a deleted entity is not found")
    void update() {
        Tank tank = save("T1", "20000");
        tank.capacityLitres = new BigDecimal("25000");

        repository.save(tank);

        assertEquals(new BigDecimal("25000"), repository.findById(tank.id()).orElseThrow().capacityLitres);
        repository.deleteById(tank.id());
        assertThrows(ResourceNotFoundException.class, () -> repository.save(tank));
    }

    @Test
    @DisplayName("find, exists and delete")
    void findExistsDelete() {
        Tank tank = save("T1", "20000");

        assertTrue(repository.existsById(tank.id()));
        assertEquals(Optional.empty(), repository.findById(99L));
        assertTrue(repository.deleteById(tank.id()));
        assertFalse(repository.deleteById(tank.id()));
        assertFalse(repository.existsById(tank.id()));
    }

    @Test
    @DisplayName("findAll orders by id")
    void findAllById() {
        save("T3", "1");
        save("T1", "2");

        assertEquals(List.of("T3", "T1"), repository.findAll().stream().map(t -> t.number).toList());
    }

    @Test
    @DisplayName("paging applies sort, offset and size, with an id tie-break and nulls last")
    void paging() {
        save("T4", "15000");
        save("T2", "20000");
        save("T3", "15000");
        save("T1", null);
        save("T5", "30000");
        PageRequest request = new PageRequest(0, 3, Sort.by(Sort.Order.asc("capacityLitres")));

        Page<Tank> first = repository.findAll(request);
        Page<Tank> second = repository.findAll(new PageRequest(1, 3, request.sort()));

        assertEquals(List.of("T4", "T3", "T2"), first.content().stream().map(t -> t.number).toList());
        assertEquals(List.of("T5", "T1"), second.content().stream().map(t -> t.number).toList());
        assertEquals(5L, first.totalElements());
        assertEquals(2, first.totalPages());
    }

    @Test
    @DisplayName("descending sort and multiple orders")
    void multipleOrders() {
        save("T2", "15000");
        save("T1", "15000");
        save("T3", "30000");

        Page<Tank> page = repository.findAll(new PageRequest(0, 10,
                Sort.by(Sort.Order.desc("capacityLitres"), Sort.Order.asc("number"))));

        assertEquals(List.of("T3", "T1", "T2"), page.content().stream().map(t -> t.number).toList());
    }

    @Test
    @DisplayName("concurrent inserts from many threads get unique, gap-free ids")
    void concurrentInserts() throws Exception {
        int threads = 8;
        int perThread = 250;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        Set<Long> ids = ConcurrentHashMap.newKeySet();
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();   // release all threads at once to maximise contention
                    for (int i = 0; i < perThread; i++) {
                        ids.add(repository.save(new Tank("T", "1")).id());
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(threads * perThread, ids.size());
        assertEquals((long) threads * perThread, repository.count());
        assertEquals(LongStream.rangeClosed(1, threads * perThread).boxed().collect(Collectors.toSet()), ids);
    }
}
