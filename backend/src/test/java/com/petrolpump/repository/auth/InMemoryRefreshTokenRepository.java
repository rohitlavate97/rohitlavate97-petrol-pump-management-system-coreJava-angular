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
 * Test fake. {@link #revokeIfActive} uses {@code computeIfPresent}, which is atomic per key in a
 * {@code ConcurrentHashMap}: the same single-winner guarantee as the conditional SQL UPDATE.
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

    @Override
    public boolean revokeIfActive(long id, Instant now) {
        boolean[] won = new boolean[1];
        rows.computeIfPresent(id, (key, row) -> {
            if (row.isRevoked()) {
                return row;
            }
            won[0] = true;
            return revoked(row, now);
        });
        return won[0];
    }

    @Override
    public void linkReplacement(long id, long replacedById) {
        rows.computeIfPresent(id, (key, row) -> new RefreshToken(row.id(), row.userId(), row.tokenHash(), row.familyId(),
                row.expiresAt(), row.revokedAt(), replacedById, row.createdAt()));
    }

    @Override
    public int revokeFamily(UUID familyId, Instant now) {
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

    private static RefreshToken revoked(RefreshToken row, Instant now) {
        return new RefreshToken(row.id(), row.userId(), row.tokenHash(), row.familyId(), row.expiresAt(), now,
                row.replacedById(), row.createdAt());
    }

    public List<RefreshToken> all() {
        return new ArrayList<>(rows.values());
    }
}
