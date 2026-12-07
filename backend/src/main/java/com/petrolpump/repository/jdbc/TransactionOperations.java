package com.petrolpump.repository.jdbc;

import java.util.function.Supplier;

/**
 * The transaction API services depend on. {@link TransactionManager} implements it; service unit
 * tests use a pass-through implementation instead of mocking JDBC (interface segregation: services
 * need only this, not the connection-provider side of the manager).
 */
public interface TransactionOperations {

    <T> T inTransaction(Supplier<T> work);

    <T> T inTransaction(TransactionManager.Isolation isolation, Supplier<T> work);

    void runInTransaction(Runnable work);

    /** Runs work directly, without a database: for unit tests of services. */
    static TransactionOperations passThrough() {
        return new TransactionOperations() {
            @Override
            public <T> T inTransaction(Supplier<T> work) {
                return work.get();
            }

            @Override
            public <T> T inTransaction(TransactionManager.Isolation isolation, Supplier<T> work) {
                return work.get();
            }

            @Override
            public void runInTransaction(Runnable work) {
                work.run();
            }
        };
    }
}
