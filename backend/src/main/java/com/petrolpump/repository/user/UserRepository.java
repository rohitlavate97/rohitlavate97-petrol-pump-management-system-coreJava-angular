package com.petrolpump.repository.user;

import com.petrolpump.entity.User;
import com.petrolpump.repository.CrudRepository;

import java.util.Optional;

/**
 * Persistence for {@link User}. Lookups normalize their argument the same way the entity does,
 * so they are case-insensitive. Users are soft-deleted: {@link #deleteById} sets
 * {@code deleted_at}, and deleted users are invisible to every query.
 */
public interface UserRepository extends CrudRepository<User, Long> {

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);
}
