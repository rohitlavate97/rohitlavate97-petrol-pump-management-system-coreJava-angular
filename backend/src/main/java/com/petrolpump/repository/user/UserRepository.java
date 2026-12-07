package com.petrolpump.repository.user;

import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.CrudRepository;

import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;

import java.time.Instant;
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

    /** One page of non-deleted users matching the criteria, sorted by whitelisted fields. */
    Page<User> search(UserSearchCriteria criteria, PageRequest request);

    /** Active (not deleted, status ACTIVE) users holding {@code role}. */
    long countActiveWithRole(RoleCode role);

    /**
     * Locks the {@code roles} row of {@code role} until the current transaction ends
     * ({@code SELECT ... FOR UPDATE}). Transactions that change who holds a privileged role take
     * this lock first, so they run one at a time - two administrators demoting each other at the
     * same moment can't leave the system without a SUPER_ADMIN. Must be called inside a transaction.
     */
    void lockRole(RoleCode role);

    /**
     * Atomically counts one failed login; when the count reaches {@code threshold}, locks the account
     * until {@code lockUntil} and restarts the count. A single UPDATE, so concurrent wrong guesses
     * cannot overwrite each other's increments (no lost update).
     *
     * @return the stored outcome
     */
    FailedLogin recordFailedLogin(long userId, int threshold, Instant lockUntil);

    /** Resets the failure count and any temporary lock, and records the login time. */
    void recordSuccessfulLogin(long userId, Instant at);

    /**
     * @param attempts    failures counted since the last success or lock (0 right after locking)
     * @param lockedUntil the lock-out end if one is in force, else {@code null}
     */
    record FailedLogin(int attempts, Instant lockedUntil) {
    }
}
