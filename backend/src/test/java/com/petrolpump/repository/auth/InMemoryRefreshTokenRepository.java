package com.petrolpump.repository.auth;

import com.petrolpump.entity.RefreshToken;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Test fake. Writes are synchronized, giving the same single-winner guarantee as the conditional
 * SQL UPDATE; reads see each row change as one atomic map update.
 */
public final class InMemoryRefreshTokenRepository implements RefreshTokenRepository {

    private final AtomicLong ids = new AtomicLong();
    private final Map<Long, RefreshToken> rows = new ConcurrentHashMap<>();

    @Override
    public long insert(NewRefreshToken token) {
        long id = ids.incrementAndGet();
        rows.put(id, new RefreshToken(id, token.userId(), token.tokenHash(), token.familyId(), token.expiresAt(),
                null, null, token.createdAt()));
        return id;
    }

    @Override
    public Optional<RefreshToken> findByHash(String tokenHash) {
        return rows.values().stream().filter(row -> row.tokenHash().equals(tokenHash)).findFirst();
    }

    /**
     * Synchronized check-and-act; the old row changes to "revoked and linked" in one map update
     * after the successor exists, so unsynchronized readers never see a half-done rotation.
     */
    @Override
    public synchronized Optional<Long> rotate(long currentId, NewRefreshToken successor, Instant now) {
        RefreshToken current = rows.get(currentId);
        if (current == null || current.isRevoked()) {
            return Optional.empty();
        }
        long successorId = insert(successor);
        rows.put(currentId, new RefreshToken(current.id(), current.userId(), current.tokenHash(), current.familyId(),
                current.expiresAt(), now, successorId, current.createdAt()));
        return Optional.of(successorId);
    }

    @Override
    public synchronized int revokeFamily(UUID familyId, Instant now) {
        int[] count = new int[1];
        for (Long id : List.copyOf(rows.keySet())) {
            rows.computeIfPresent(id, (key, row) -> {
                if (!row.familyId().equals(familyId) || row.isRevoked()) {
                    return row;
                }
                count[0]++;
                return revoked(row, now);
            });
        }
        return count[0];
    }

    @Override
    public synchronized int revokeAllForUser(long userId, Instant now) {
        int count = 0;
        for (RefreshToken row : List.copyOf(rows.values())) {
            if (row.userId() == userId && !row.isRevoked()) {
                rows.put(row.id(), revoked(row, now));
                count++;
            }
        }
        return count;
    }

    @Override
    public synchronized int deleteExpired(Instant cutoff) {
        int before = rows.size();
        rows.values().removeIf(row -> row.expiresAt().isBefore(cutoff));
        return before - rows.size();
    }

    private static RefreshToken revoked(RefreshToken row, Instant now) {
        return new RefreshToken(row.id(), row.userId(), row.tokenHash(), row.familyId(), row.expiresAt(), now,
                row.replacedById(), row.createdAt());
    }

    public List<RefreshToken> all() {
        return new ArrayList<>(rows.values());
    }
}
