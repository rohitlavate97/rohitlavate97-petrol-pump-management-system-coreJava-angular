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
     * Revokes the token only if it is still active - one conditional UPDATE, so of several
     * concurrent callers exactly one gets {@code true}. This is the single-use guarantee.
     */
    boolean revokeIfActive(long id, Instant now);

    /** Records which token replaced a rotated one (marks it as rotated for reuse detection). */
    void linkReplacement(long id, long replacedById);

    /** Revokes every still-active token of a family. @return how many were revoked */
    int revokeFamily(UUID familyId, Instant now);
}
