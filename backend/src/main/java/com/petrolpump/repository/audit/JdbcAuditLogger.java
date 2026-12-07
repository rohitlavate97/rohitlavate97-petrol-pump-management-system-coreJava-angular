package com.petrolpump.repository.audit;

import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.util.JsonCodec;

import java.time.Clock;
import java.util.Objects;

/** Writes audit events to {@code audit_logs}; the change summary goes into a JSONB column. */
public final class JdbcAuditLogger implements AuditLogger {

    static final String INSERT = """
            INSERT INTO audit_logs (actor_user_id, action, entity_type, entity_id, changes, request_id, ip_address, created_at)
            VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?)""";

    private final JdbcTemplate jdbc;
    private final JsonCodec jsonCodec;
    private final Clock clock;

    public JdbcAuditLogger(JdbcTemplate jdbc, JsonCodec jsonCodec, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.jsonCodec = Objects.requireNonNull(jsonCodec, "jsonCodec");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void record(AuditEvent event) {
        // JSON travels as a bound string and is cast in SQL: no driver-specific PGobject needed.
        String changes = event.changes().isEmpty() ? null : jsonCodec.writeString(event.changes());
        jdbc.update(INSERT, event.actorUserId(), event.action(), event.entityType(), event.entityId(), changes,
                event.metadata().requestId(), event.metadata().ipAddress(), clock.instant());
    }
}
