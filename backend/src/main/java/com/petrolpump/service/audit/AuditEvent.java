package com.petrolpump.service.audit;

import com.petrolpump.service.RequestMetadata;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One audit record: who did what to which entity, with a summary of the change.
 *
 * <p>Audit rows are append-only and kept for years, so secrets must never enter them. The compact
 * constructor rejects change keys that look like credentials - a guard against a future caller
 * passing a whole request map.
 *
 * @param action      e.g. {@code USER_REGISTERED}
 * @param entityType  e.g. {@code User}
 * @param entityId    affected entity id, if any
 * @param actorUserId acting user; {@code null} for anonymous actions such as registration
 * @param changes     small, non-sensitive summary; serialized to JSONB
 */
public record AuditEvent(String action, String entityType, Long entityId, Long actorUserId,
                         Map<String, Object> changes, RequestMetadata metadata) {

    private static final Set<String> FORBIDDEN_KEY_FRAGMENTS = Set.of("password", "secret", "token", "hash");

    public AuditEvent {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(entityType, "entityType");
        changes = Map.copyOf(changes);
        metadata = metadata == null ? RequestMetadata.none() : metadata;
        for (String key : changes.keySet()) {
            String lower = key.toLowerCase(Locale.ROOT);
            if (FORBIDDEN_KEY_FRAGMENTS.stream().anyMatch(lower::contains)) {
                throw new IllegalArgumentException("Audit changes must not contain credential-like key '" + key + "'");
            }
        }
    }
}
