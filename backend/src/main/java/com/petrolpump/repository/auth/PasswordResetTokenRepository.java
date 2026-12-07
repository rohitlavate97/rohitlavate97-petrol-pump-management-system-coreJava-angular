package com.petrolpump.repository.auth;

import java.time.Instant;
import java.util.Optional;

/** One-time password-reset tokens (table {@code password_reset_tokens}); only hashes are stored. */
public interface PasswordResetTokenRepository {

    void insert(long userId, String tokenHash, Instant expiresAt, Instant createdAt);

    /** The user of a token that is unused and not expired at {@code now}. Does not consume it. */
    Optional<Long> findActiveUserId(String tokenHash, Instant now);

    /**
     * Marks the token used if it is still unused and unexpired - a conditional UPDATE, so of
     * several concurrent callers exactly one gets {@code true}.
     */
    boolean consume(String tokenHash, Instant now);

    /** Marks every unused token of the user as used (a newer request or a completed reset). */
    int invalidateForUser(long userId, Instant now);

    /** Deletes tokens that expired before {@code cutoff}, used or not. */
    int deleteExpired(Instant cutoff);
}
