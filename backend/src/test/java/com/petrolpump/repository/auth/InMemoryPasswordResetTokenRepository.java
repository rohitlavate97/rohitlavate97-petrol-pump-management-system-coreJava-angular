package com.petrolpump.repository.auth;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Test fake; synchronized writes give the same single-use guarantee as the conditional UPDATE. */
public final class InMemoryPasswordResetTokenRepository implements PasswordResetTokenRepository {

    /** One stored row. */
    public record Row(long userId, String tokenHash, Instant expiresAt, Instant usedAt) {
    }

    private final List<Row> rows = new ArrayList<>();

    @Override
    public synchronized void insert(long userId, String tokenHash, Instant expiresAt, Instant createdAt) {
        rows.add(new Row(userId, tokenHash, expiresAt, null));
    }

    @Override
    public synchronized Optional<Long> findActiveUserId(String tokenHash, Instant now) {
        return rows.stream().filter(row -> active(row, tokenHash, now)).map(Row::userId).findFirst();
    }

    @Override
    public synchronized boolean consume(String tokenHash, Instant now) {
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (active(row, tokenHash, now)) {
                rows.set(i, new Row(row.userId(), row.tokenHash(), row.expiresAt(), now));
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized int invalidateForUser(long userId, Instant now) {
        int count = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.userId() == userId && row.usedAt() == null) {
                rows.set(i, new Row(row.userId(), row.tokenHash(), row.expiresAt(), now));
                count++;
            }
        }
        return count;
    }

    @Override
    public synchronized int deleteExpired(Instant cutoff) {
        int before = rows.size();
        rows.removeIf(row -> row.expiresAt().isBefore(cutoff));
        return before - rows.size();
    }

    public synchronized List<Row> all() {
        return List.copyOf(rows);
    }

    private static boolean active(Row row, String tokenHash, Instant now) {
        return row.tokenHash().equals(tokenHash) && row.usedAt() == null && now.isBefore(row.expiresAt());
    }
}
