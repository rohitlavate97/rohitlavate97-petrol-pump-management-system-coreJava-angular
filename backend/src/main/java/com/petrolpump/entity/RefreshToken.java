package com.petrolpump.entity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A stored refresh token (table {@code refresh_tokens}). Immutable: a row is inserted once and
 * then only revoked, so a record fits better than a mutable entity.
 *
 * @param tokenHash    SHA-256 of the token the client holds - the token itself is never stored
 * @param familyId     shared by every token descending from one login
 * @param revokedAt    set when rotated, logged out or revoked as a family
 * @param replacedById the token that replaced this one on rotation; non-null means "rotated", so
 *                     presenting this token again is reuse
 */
public record RefreshToken(long id, long userId, String tokenHash, UUID familyId, Instant expiresAt,
                           Instant revokedAt, Long replacedById, Instant createdAt) {

    public RefreshToken {
        Objects.requireNonNull(tokenHash, "tokenHash");
        Objects.requireNonNull(familyId, "familyId");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean wasRotated() {
        return replacedById != null;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    /** Masks the hash: not secret, but no reason to spread it through logs. */
    @Override
    public String toString() {
        return "RefreshToken[id=" + id + ", userId=" + userId + ", familyId=" + familyId + ", expiresAt=" + expiresAt
                + ", revokedAt=" + revokedAt + ", replacedById=" + replacedById + "]";
    }
}
