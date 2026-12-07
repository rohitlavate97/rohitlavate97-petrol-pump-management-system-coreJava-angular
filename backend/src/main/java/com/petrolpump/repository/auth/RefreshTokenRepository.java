package com.petrolpump.repository.auth;

import com.petrolpump.entity.RefreshToken;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Storage for refresh tokens (hashes only). */
public interface RefreshTokenRepository {

    /** What to insert; the client-held token never reaches this layer, only its hash. */
    record NewRefreshToken(long userId, String tokenHash, UUID familyId, Instant expiresAt,
                           String userAgent, String ipAddress, Instant createdAt) {
    }

    /** @return the new row's id */
    long insert(NewRefreshToken token);

    Optional<RefreshToken> findByHash(String tokenHash);

    /**
     * Rotates {@code currentId}: if it is still active, revokes it, stores {@code successor} and
     * links the two (marking the old one as rotated, for reuse detection) - all or nothing. Of
     * several concurrent callers exactly one succeeds: this is the single-use guarantee.
     * The JDBC implementation must run inside a transaction so no reader sees a revoked token
     * that is not yet linked to its successor.
     *
     * @return the successor's id, or empty if the token was no longer active (lost a race)
     */
    Optional<Long> rotate(long currentId, NewRefreshToken successor, Instant now);

    /** Revokes every still-active token of a family. @return how many were revoked */
    int revokeFamily(UUID familyId, Instant now);

    /** Revokes every still-active token of a user - all sessions on all devices. */
    int revokeAllForUser(long userId, Instant now);

    /**
     * Deletes tokens that expired before {@code cutoff}. Expired tokens can't be used or reused,
     * so keeping them adds nothing but table size.
     *
     * @return rows deleted
     */
    int deleteExpired(Instant cutoff);
}
