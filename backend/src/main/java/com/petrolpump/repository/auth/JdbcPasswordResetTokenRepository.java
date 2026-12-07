package com.petrolpump.repository.auth;

import com.petrolpump.repository.jdbc.JdbcTemplate;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link PasswordResetTokenRepository}. */
public final class JdbcPasswordResetTokenRepository implements PasswordResetTokenRepository {

    private final JdbcTemplate jdbc;

    public JdbcPasswordResetTokenRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void insert(long userId, String tokenHash, Instant expiresAt, Instant createdAt) {
        jdbc.update("INSERT INTO password_reset_tokens (user_id, token_hash, expires_at, created_at) VALUES (?, ?, ?, ?)",
                userId, tokenHash, expiresAt, createdAt);
    }

    @Override
    public Optional<Long> findActiveUserId(String tokenHash, Instant now) {
        return jdbc.queryForOptional("""
                SELECT user_id FROM password_reset_tokens
                 WHERE token_hash = ? AND used_at IS NULL AND expires_at > ?""",
                (rs, row) -> rs.getLong("user_id"), tokenHash, now);
    }

    @Override
    public boolean consume(String tokenHash, Instant now) {
        return jdbc.update("""
                UPDATE password_reset_tokens SET used_at = ?
                 WHERE token_hash = ? AND used_at IS NULL AND expires_at > ?""", now, tokenHash, now) == 1;
    }

    @Override
    public int invalidateForUser(long userId, Instant now) {
        return jdbc.update("UPDATE password_reset_tokens SET used_at = ? WHERE user_id = ? AND used_at IS NULL", now, userId);
    }

    @Override
    public int deleteExpired(Instant cutoff) {
        return jdbc.update("DELETE FROM password_reset_tokens WHERE expires_at < ?", cutoff);
    }
}
