package com.petrolpump.service.audit;

import com.petrolpump.service.RequestMetadata;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuditEventTest {

    @Test
    @DisplayName("credential-like change keys are refused")
    void refusesSecrets() {
        for (String key : new String[] {"password", "newPassword", "passwordHash", "refreshToken", "clientSecret"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new AuditEvent("USER_UPDATED", "User", 1L, 1L, Map.of(key, "x"), RequestMetadata.none()), key);
        }
    }

    @Test
    @DisplayName("ordinary changes and missing metadata are accepted")
    void accepts() {
        AuditEvent event = new AuditEvent("USER_REGISTERED", "User", 7L, null, Map.of("username", "asha.k"), null);

        assertEquals(RequestMetadata.none(), event.metadata());
        assertEquals("asha.k", event.changes().get("username"));
    }
}
