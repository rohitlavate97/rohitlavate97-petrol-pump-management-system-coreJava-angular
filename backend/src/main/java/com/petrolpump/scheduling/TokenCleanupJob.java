package com.petrolpump.scheduling;

import com.petrolpump.repository.auth.PasswordResetTokenRepository;
import com.petrolpump.repository.auth.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/** Deletes expired refresh and password-reset tokens: they can't be used any more, only take space. */
public final class TokenCleanupJob implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);

    private final RefreshTokenRepository refreshTokens;
    private final PasswordResetTokenRepository resetTokens;
    private final Clock clock;

    public TokenCleanupJob(RefreshTokenRepository refreshTokens, PasswordResetTokenRepository resetTokens, Clock clock) {
        this.refreshTokens = Objects.requireNonNull(refreshTokens, "refreshTokens");
        this.resetTokens = Objects.requireNonNull(resetTokens, "resetTokens");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void run() {
        Instant now = clock.instant();
        int refresh = refreshTokens.deleteExpired(now);
        int reset = resetTokens.deleteExpired(now);
        if (refresh + reset > 0) {
            log.info("Token cleanup removed {} refresh and {} password-reset token(s)", refresh, reset);
        }
    }
}
