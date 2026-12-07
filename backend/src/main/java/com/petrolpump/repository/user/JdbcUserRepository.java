package com.petrolpump.repository.user;

import com.petrolpump.entity.User;
import com.petrolpump.entity.UserRestorer;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;
import com.petrolpump.repository.jdbc.TransactionManager;

import java.sql.Array;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC implementation of {@link UserRepository}.
 *
 * <p><b>No N+1 queries:</b> users and their roles are read in one statement - roles are
 * aggregated per user with {@code array_agg} - instead of one extra query per user. Grouping by
 * {@code u.id} lets PostgreSQL return every {@code u.*} column (they depend on the primary key).
 *
 * <p>Writes that touch two tables (user + roles) run inside {@link TransactionManager}, joining
 * the caller's transaction if there is one.
 */
public final class JdbcUserRepository implements UserRepository {

    /** Sortable fields for user lists (Phase 8 user administration). */
    public static final SortFields SORT_FIELDS = SortFields.builder()
            .allow("username", "u.username")
            .allow("email", "u.email")
            .allow("fullName", "u.full_name")
            .allow("createdAt", "u.created_at")
            .tieBreakColumn("u.id")
            .defaultSort(Sort.by(Sort.Order.asc("username")))
            .build();

    private static final String SELECT_USERS = """
            SELECT u.id, u.username, u.email, u.password_hash, u.full_name, u.phone, u.status,
                   u.failed_login_attempts, u.last_login_at, u.locked_until, u.created_at, u.updated_at,
                   COALESCE(array_agg(r.code) FILTER (WHERE r.code IS NOT NULL), '{}') AS role_codes
              FROM users u
              LEFT JOIN user_roles ur ON ur.user_id = u.id
              LEFT JOIN roles r ON r.id = ur.role_id
             WHERE u.deleted_at IS NULL""";

    private static final String GROUP_BY = " GROUP BY u.id";

    static final RowMapper<User> USER_ROW = (rs, row) -> UserRestorer.restore(
            rs.getLong("id"),
            rs.getString("username"),
            rs.getString("email"),
            rs.getString("password_hash"),
            rs.getString("full_name"),
            rs.getString("phone"),
            Columns.enumValue(rs, "status", UserStatus.class),
            rs.getInt("failed_login_attempts"),
            Columns.instant(rs, "last_login_at"),
            Columns.instant(rs, "locked_until"),
            Columns.instant(rs, "created_at"),
            Columns.instant(rs, "updated_at"),
            roles(rs.getArray("role_codes")));

    private final JdbcTemplate jdbc;
    private final TransactionManager transactions;
    private final Clock clock;

    public JdbcUserRepository(JdbcTemplate jdbc, TransactionManager transactions, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Converts the SQL array of role codes; {@code free()} releases driver resources. */
    static EnumSet<RoleCode> roles(Array array) throws SQLException {
        EnumSet<RoleCode> roles = EnumSet.noneOf(RoleCode.class);
        if (array == null) {
            return roles;
        }
        try {
            for (Object code : (Object[]) array.getArray()) {
                roles.add(RoleCode.valueOf((String) code));
            }
            return roles;
        } finally {
            array.free();
        }
    }

    @Override
    public User save(User user) {
        Objects.requireNonNull(user, "user");
        return transactions.inTransaction(() -> user.isNew() ? insert(user) : update(user));
    }

    private User insert(User user) {
        user.markCreated(clock.instant());
        long id = jdbc.insertAndReturnId("""
                INSERT INTO users (username, email, password_hash, full_name, phone, status,
                                   failed_login_attempts, last_login_at, locked_until, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                user.username(), user.email(), user.passwordHash(), user.fullName(), user.phone(), user.status(),
                user.failedLoginAttempts(), user.lastLoginAt(), user.lockedUntil(), user.createdAt(), user.updatedAt());
        user.assignId(id);
        insertRoles(user);
        return user;
    }

    private User update(User user) {
        Instant now = clock.instant();
        // The username is immutable once created, so it is not part of the UPDATE.
        int updated = jdbc.update("""
                UPDATE users
                   SET email = ?, password_hash = ?, full_name = ?, phone = ?, status = ?,
                       failed_login_attempts = ?, last_login_at = ?, locked_until = ?, updated_at = ?
                 WHERE id = ? AND deleted_at IS NULL""",
                user.email(), user.passwordHash(), user.fullName(), user.phone(), user.status(),
                user.failedLoginAttempts(), user.lastLoginAt(), user.lockedUntil(), now, user.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("User", user.id());
        }
        user.markUpdated(now);
        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", user.id());
        insertRoles(user);
        return user;
    }

    private void insertRoles(User user) {
        List<Object[]> rows = new ArrayList<>();
        for (RoleCode role : user.roles()) {
            rows.add(new Object[] {user.id(), role});
        }
        jdbc.batchUpdate("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = ?", rows);
    }

    @Override
    public Optional<User> findById(Long id) {
        return jdbc.queryForOptional(SELECT_USERS + " AND u.id = ?" + GROUP_BY, USER_ROW, id);
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return jdbc.queryForOptional(SELECT_USERS + " AND u.username = ?" + GROUP_BY, USER_ROW, User.normalizeUsername(username));
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return jdbc.queryForOptional(SELECT_USERS + " AND u.email = ?" + GROUP_BY, USER_ROW, User.normalizeEmail(email));
    }

    @Override
    public boolean existsByUsername(String username) {
        return jdbc.queryForLong("SELECT count(*) FROM users WHERE username = ? AND deleted_at IS NULL",
                User.normalizeUsername(username)) > 0;
    }

    @Override
    public boolean existsByEmail(String email) {
        return jdbc.queryForLong("SELECT count(*) FROM users WHERE email = ? AND deleted_at IS NULL",
                User.normalizeEmail(email)) > 0;
    }

    @Override
    public List<User> findAll() {
        return jdbc.query(SELECT_USERS + GROUP_BY + " ORDER BY u.id", USER_ROW);
    }

    @Override
    public Page<User> findAll(PageRequest request) {
        return jdbc.queryPage(SELECT_USERS + GROUP_BY, "SELECT count(*) FROM users u WHERE u.deleted_at IS NULL",
                USER_ROW, request, SORT_FIELDS);
    }

    @Override
    public Page<User> search(UserSearchCriteria criteria, PageRequest request) {
        StringBuilder conditions = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (criteria.role() != null) {
            // EXISTS, not a join filter: the aggregated role list must still show all roles.
            conditions.append("""
                     AND EXISTS (SELECT 1 FROM user_roles fur JOIN roles fr ON fr.id = fur.role_id
                                  WHERE fur.user_id = u.id AND fr.code = ?)""");
            params.add(criteria.role());
        }
        if (criteria.status() != null) {
            conditions.append(" AND u.status = ?");
            params.add(criteria.status());
        }
        if (criteria.term() != null) {
            // A user typing "a_b" means the characters a, _, b - not "a, any character, b".
            String pattern = "%" + escapeLike(criteria.term()) + "%";
            conditions.append(" AND (u.username LIKE ? ESCAPE '\\' OR u.email LIKE ? ESCAPE '\\'"
                    + " OR lower(u.full_name) LIKE ? ESCAPE '\\')");
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        Object[] args = params.toArray();
        return jdbc.queryPage(SELECT_USERS + conditions + GROUP_BY,
                "SELECT count(*) FROM users u WHERE u.deleted_at IS NULL" + conditions, USER_ROW, request, SORT_FIELDS, args);
    }

    /** Escapes LIKE wildcards so user input matches literally (escape character: backslash). */
    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    @Override
    public long countActiveWithRole(RoleCode role) {
        return jdbc.queryForLong("""
                SELECT count(*) FROM users u
                  JOIN user_roles ur ON ur.user_id = u.id
                  JOIN roles r ON r.id = ur.role_id
                 WHERE r.code = ? AND u.status = 'ACTIVE' AND u.deleted_at IS NULL""", role);
    }

    @Override
    public void lockRole(RoleCode role) {
        jdbc.queryForLong("SELECT id FROM roles WHERE code = ? FOR UPDATE", role);
    }

    @Override
    public boolean existsById(Long id) {
        return jdbc.queryForLong("SELECT count(*) FROM users WHERE id = ? AND deleted_at IS NULL", id) > 0;
    }

    @Override
    public long count() {
        return jdbc.queryForLong("SELECT count(*) FROM users WHERE deleted_at IS NULL");
    }

    @Override
    public FailedLogin recordFailedLogin(long userId, int threshold, Instant lockUntil) {
        // Every SET expression sees the row as it was before this UPDATE, so both CASEs test the
        // same incremented value. RETURNING gives the outcome without a second query.
        return jdbc.queryForObject("""
                UPDATE users
                   SET failed_login_attempts = CASE WHEN failed_login_attempts + 1 >= ? THEN 0
                                                    ELSE failed_login_attempts + 1 END,
                       locked_until          = CASE WHEN failed_login_attempts + 1 >= ? THEN ?
                                                    ELSE locked_until END,
                       updated_at            = ?
                 WHERE id = ? AND deleted_at IS NULL
                RETURNING failed_login_attempts, locked_until""",
                (rs, row) -> new FailedLogin(rs.getInt("failed_login_attempts"), Columns.instant(rs, "locked_until")),
                threshold, threshold, lockUntil, clock.instant(), userId);
    }

    @Override
    public void recordSuccessfulLogin(long userId, Instant at) {
        jdbc.update("""
                UPDATE users SET failed_login_attempts = 0, locked_until = NULL, last_login_at = ?, updated_at = ?
                 WHERE id = ? AND deleted_at IS NULL""", at, clock.instant(), userId);
    }

    /** Soft delete: the row stays for audit and foreign keys; username and e-mail become free. */
    @Override
    public boolean deleteById(Long id) {
        Instant now = clock.instant();
        return jdbc.update("UPDATE users SET deleted_at = ?, updated_at = ? WHERE id = ? AND deleted_at IS NULL",
                now, now, id) > 0;
    }
}
