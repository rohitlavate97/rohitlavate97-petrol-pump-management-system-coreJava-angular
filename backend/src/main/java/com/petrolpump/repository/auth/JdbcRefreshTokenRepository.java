package com.petrolpump.repository.auth;

import com.petrolpump.entity.RefreshToken;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** JDBC implementation of {@link RefreshTokenRepository}. */
public final class JdbcRefreshTokenRepository implements RefreshTokenRepository {

    static final RowMapper<RefreshToken> ROW = (rs, row) -> new RefreshToken(
            rs.getLong("id"),
            rs.getLong("user_id"),
            rs.getString("token_hash"),
            rs.getObject("family_id", UUID.class),
            Columns.instant(rs, "expires_at"),
            Columns.instant(rs, "revoked_at"),
            Columns.longOrNull(rs, "replaced_by_id"),
            Columns.instant(rs, "created_at"));

    private final JdbcTemplate jdbc;

    public JdbcRefreshTokenRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public long insert(NewRefreshToken token) {
        return jdbc.insertAndReturnId("""
                INSERT INTO refresh_tokens (user_id, token_hash, family_id, expires_at, user_agent, ip_address, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                token.userId(), token.tokenHash(), token.familyId(), token.expiresAt(),
                truncate(token.userAgent(), 255), token.ipAddress(), token.createdAt());
    }

    @Override
    public Optional<RefreshToken> findByHash(String tokenHash) {
        return jdbc.queryForOptional("""
                SELECT id, user_id, token_hash, family_id, expires_at, revoked_at, replaced_by_id, created_at
                  FROM refresh_tokens WHERE token_hash = ?""", ROW, tokenHash);
    }

    /** Call inside a transaction (the service does): the three statements must commit together. */
    @Override
    public Optional<Long> rotate(long currentId, NewRefreshToken successor, Instant now) {
        // The WHERE clause is the guard: PostgreSQL row-locks the row, so a concurrent UPDATE waits
        // for this transaction, then re-checks "revoked_at IS NULL" against the committed row and
        // updates nothing.
        int claimed = jdbc.update("UPDATE refresh_tokens SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL",
                now, currentId);
        if (claimed == 0) {
            return Optional.empty();
        }
        long successorId = insert(successor);
        jdbc.update("UPDATE refresh_tokens SET replaced_by_id = ? WHERE id = ?", successorId, currentId);
        return Optional.of(successorId);
    }

    @Override
    public int revokeFamily(UUID familyId, Instant now) {
        return jdbc.update("UPDATE refresh_tokens SET revoked_at = ? WHERE family_id = ? AND revoked_at IS NULL",
                now, familyId);
    }

    @Override
    public int revokeAllForUser(long userId, Instant now) {
        return jdbc.update("UPDATE refresh_tokens SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL", now, userId);
    }

    @Override
    public int deleteExpired(Instant cutoff) {
        // replaced_by_id references other rows of the same family; clear links into the doomed rows
        // first so the delete can't hit the self-referencing foreign key.
        jdbc.update("""
                UPDATE refresh_tokens SET replaced_by_id = NULL
                 WHERE replaced_by_id IN (SELECT id FROM refresh_tokens WHERE expires_at < ?)""", cutoff);
        return jdbc.update("DELETE FROM refresh_tokens WHERE expires_at < ?", cutoff);
    }

    /** User-Agent headers can be arbitrarily long; the column is VARCHAR(255). */
    static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
