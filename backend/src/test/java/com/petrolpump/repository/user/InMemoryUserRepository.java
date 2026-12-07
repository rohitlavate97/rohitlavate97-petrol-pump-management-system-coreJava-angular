package com.petrolpump.repository.user;

import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.InMemoryRepository;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Test fake for {@link UserRepository}: same case-insensitive lookups and the same uniqueness
 * failures as the database's {@code users_username_key} / {@code users_email_key} indexes, so a
 * service test can't pass with duplicates the real schema would reject. (Check-then-act, so not
 * race-proof like the real index - fine for single-threaded service tests.)
 */
public class InMemoryUserRepository extends InMemoryRepository<User> implements UserRepository {

    public InMemoryUserRepository(Clock clock) {
        super("User", User::new, Map.of(
                "username", InMemoryRepository.by(User::username),
                "email", InMemoryRepository.by(User::email),
                "fullName", InMemoryRepository.by(User::fullName),
                "createdAt", InMemoryRepository.by(User::createdAt)), clock);
    }

    @Override
    public User save(User user) {
        boolean usernameTaken = findByUsername(user.username()).filter(other -> !other.equals(user)).isPresent();
        boolean emailTaken = findByEmail(user.email()).filter(other -> !other.equals(user)).isPresent();
        if (usernameTaken || emailTaken) {
            String constraint = usernameTaken ? "users_username_key" : "users_email_key";
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE, constraint,
                    "duplicate key value violates unique constraint \"" + constraint + "\"", null);
        }
        return super.save(user);
    }

    /** Synchronized: the read-modify-write must be atomic, like the single SQL UPDATE. */
    @Override
    public synchronized FailedLogin recordFailedLogin(long userId, int threshold, Instant lockUntil) {
        User user = findById(userId).orElseThrow();
        if (user.recordFailedLogin() >= threshold) {
            user.lockUntil(lockUntil);
        }
        super.save(user);
        return new FailedLogin(user.failedLoginAttempts(), user.lockedUntil());
    }

    @Override
    public synchronized void recordSuccessfulLogin(long userId, Instant at) {
        User user = findById(userId).orElseThrow();
        user.recordSuccessfulLogin(at);
        super.save(user);
    }

    @Override
    public Page<User> search(UserSearchCriteria criteria, PageRequest request) {
        return page(user -> (criteria.role() == null || user.hasRole(criteria.role()))
                && (criteria.status() == null || user.status() == criteria.status())
                && (criteria.term() == null || user.username().contains(criteria.term())
                    || user.email().contains(criteria.term())
                    || user.fullName().toLowerCase(Locale.ROOT).contains(criteria.term())), request);
    }

    @Override
    public long countActiveWithRole(RoleCode role) {
        return findAll().stream().filter(user -> user.status() == UserStatus.ACTIVE && user.hasRole(role)).count();
    }

    /** No-op: the fake's tests are single-threaded; the real lock is tested against PostgreSQL. */
    @Override
    public void lockRole(RoleCode role) {
    }

    @Override
    public Optional<User> findByUsername(String username) {
        String normalized = User.normalizeUsername(username);
        return findAll().stream().filter(user -> user.username().equals(normalized)).findFirst();
    }

    @Override
    public Optional<User> findByEmail(String email) {
        String normalized = User.normalizeEmail(email);
        return findAll().stream().filter(user -> user.email().equals(normalized)).findFirst();
    }

    @Override
    public boolean existsByUsername(String username) {
        return findByUsername(username).isPresent();
    }

    @Override
    public boolean existsByEmail(String email) {
        return findByEmail(email).isPresent();
    }
}
