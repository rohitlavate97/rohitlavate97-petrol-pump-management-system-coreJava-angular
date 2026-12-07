package com.petrolpump.repository.jdbc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransactionOperationsTest {

    @Test
    @DisplayName("pass-through runs the work directly and returns its result")
    void passThrough() {
        TransactionOperations transactions = TransactionOperations.passThrough();
        AtomicBoolean ran = new AtomicBoolean();

        transactions.runInTransaction(() -> ran.set(true));

        assertTrue(ran.get());
        assertEquals(42, transactions.inTransaction(() -> 42));
        assertEquals("x", transactions.inTransaction(TransactionManager.Isolation.SERIALIZABLE, () -> "x"));
    }
}
