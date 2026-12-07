package com.petrolpump.repository.audit;

import com.petrolpump.repository.jdbc.ConnectionProvider;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcAuditLoggerTest {

    @Test
    @DisplayName("binds every column; the change summary is JSON cast to jsonb in SQL")
    void insertsRow() throws SQLException {
        ConnectionProvider provider = mock(ConnectionProvider.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(provider.acquire()).thenReturn(connection);
        when(connection.prepareStatement(JdbcAuditLogger.INSERT)).thenReturn(statement);
        Instant now = Instant.parse("2026-11-23T04:30:00Z");
        JdbcAuditLogger logger = new JdbcAuditLogger(new JdbcTemplate(provider), JsonCodec.defaultCodec(),
                Clock.fixed(now, ZoneOffset.UTC));

        logger.record(new AuditEvent("USER_REGISTERED", "User", 7L, null, Map.of("username", "asha.k"),
                new RequestMetadata("req-1", "203.0.113.9")));

        verify(statement).setNull(1, Types.NULL);
        verify(statement).setString(2, "USER_REGISTERED");
        verify(statement).setString(3, "User");
        verify(statement).setLong(4, 7L);
        verify(statement).setString(5, "{\"username\":\"asha.k\"}");
        verify(statement).setString(6, "req-1");
        verify(statement).setString(7, "203.0.113.9");
        verify(statement).setObject(8, OffsetDateTime.of(2026, 11, 23, 4, 30, 0, 0, ZoneOffset.UTC));
    }
}
