package com.petrolpump.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BaseEntityTest {

    static final class Tank extends BaseEntity {
        String number;

        Tank(String number) {
            this.number = number;
        }
    }

    static final class Dispenser extends BaseEntity {
    }

    private static Tank saved(long id, String number) {
        Tank tank = new Tank(number);
        tank.assignId(id);
        return tank;
    }

    @Test
    @DisplayName("same class and same assigned id are equal, whatever the other fields")
    void idEquality() {
        assertEquals(saved(7, "T1"), saved(7, "T1-renamed"));
        assertNotEquals(saved(7, "T1"), saved(8, "T1"));
    }

    @Test
    @DisplayName("different classes with the same id are not equal")
    void classMatters() {
        Dispenser dispenser = new Dispenser();
        dispenser.assignId(7);

        assertNotEquals(saved(7, "T1"), dispenser);
    }

    @Test
    @DisplayName("new entities are equal only to themselves")
    void newEntities() {
        Tank a = new Tank("T1");

        assertEquals(a, a);
        assertNotEquals(a, new Tank("T1"));
        assertNotEquals(a, null);
    }

    @Test
    @DisplayName("an entity stays findable in a HashSet after it gets its id")
    void stableHashAcrossSave() {
        Tank tank = new Tank("T1");
        Set<Tank> set = new HashSet<>();
        set.add(tank);

        tank.assignId(42);

        assertTrue(set.contains(tank));
        assertTrue(set.contains(saved(42, "T1")));
    }

    @Test
    @DisplayName("ids are assigned once and must be positive")
    void idAssignment() {
        Tank tank = new Tank("T1");
        assertTrue(tank.isNew());

        tank.assignId(1);

        assertFalse(tank.isNew());
        assertThrows(IllegalStateException.class, () -> tank.assignId(2));
        assertThrows(IllegalArgumentException.class, () -> new Tank("T2").assignId(0));
    }

    @Test
    @DisplayName("timestamps: created sets both, updated cannot precede created")
    void timestamps() {
        Instant created = Instant.parse("2026-11-20T04:30:00Z");
        Tank tank = new Tank("T1");

        assertThrows(IllegalStateException.class, () -> tank.markUpdated(created));
        tank.markCreated(created);
        assertEquals(created, tank.updatedAt());
        tank.markUpdated(created.plusSeconds(60));
        assertEquals(created.plusSeconds(60), tank.updatedAt());
        assertThrows(IllegalArgumentException.class, () -> tank.markUpdated(created.minusSeconds(1)));
    }

    @Test
    @DisplayName("toString shows class and id")
    void toStringFormat() {
        assertEquals("Tank#new", new Tank("T1").toString());
        assertEquals("Tank#3", saved(3, "T1").toString());
    }
}
