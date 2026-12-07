package com.petrolpump.repository.sale;

import com.petrolpump.entity.Customer;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** Persistence operations for walk-in and registered customers. */
public interface CustomerRepository {

    Customer save(Customer customer);

    Optional<Customer> findById(long id);

    Optional<Customer> findByIdForUpdate(long id);

    Optional<Customer> findByPhone(String phone);

    Map<Long, Customer> findByIds(Collection<Long> ids);
}
