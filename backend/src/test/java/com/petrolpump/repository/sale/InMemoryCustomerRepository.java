package com.petrolpump.repository.sale;

import com.petrolpump.entity.Customer;
import com.petrolpump.entity.CustomerRestorer;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/** Test fake enforcing {@code customers_phone_key} and {@code customers_user_key}. */
public class InMemoryCustomerRepository implements CustomerRepository {

    private final List<Customer> rows = new ArrayList<>();
    private final AtomicLong idSequence = new AtomicLong();
    private final Clock clock;

    public InMemoryCustomerRepository(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Customer save(Customer customer) {
        Long self = customer.isNew() ? null : customer.id();
        if (rows.stream().anyMatch(c -> c.phone().equals(customer.phone()) && !c.id().equals(self))) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE,
                    "customers_phone_key", "duplicate key value violates unique constraint \"customers_phone_key\"", null);
        }
        if (customer.userId() != null && rows.stream().anyMatch(
                c -> customer.userId().equals(c.userId()) && !c.id().equals(self))) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE,
                    "customers_user_key", "duplicate key value violates unique constraint \"customers_user_key\"", null);
        }
        if (customer.isNew()) {
            customer.assignId(idSequence.incrementAndGet());
            customer.markCreated(clock.instant());
        } else {
            if (!rows.removeIf(c -> c.id().equals(self))) {
                throw new ResourceNotFoundException("Customer", self);
            }
            customer.markUpdated(clock.instant());
        }
        Customer stored = CustomerRestorer.restore(customer.id(), customer.userId(), customer.name(), customer.phone(),
                customer.email(), customer.vehicleNumber(), customer.createdAt(), customer.updatedAt());
        rows.add(stored);
        return new Customer(stored);
    }

    @Override
    public synchronized Optional<Customer> findById(long id) {
        return rows.stream().filter(c -> c.id() == id).findFirst().map(Customer::new);
    }

    @Override
    public Optional<Customer> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public synchronized Optional<Customer> findByPhone(String phone) {
        String normalized = Customer.normalizePhone(phone);
        return rows.stream().filter(c -> c.phone().equals(normalized)).findFirst().map(Customer::new);
    }

    @Override
    public synchronized Map<Long, Customer> findByIds(Collection<Long> ids) {
        Map<Long, Customer> map = new LinkedHashMap<>();
        for (Long id : ids) {
            if (id != null) {
                findById(id).ifPresent(c -> map.put(id, c));
            }
        }
        return map;
    }
}
