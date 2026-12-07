package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecurityConfigTest {

    @Test
    @DisplayName("defaults to cost 12")
    void defaults() {
        assertEquals(12, SecurityConfig.from(ApplicationProperties.of(Map.of()), Environment.PROD).bcryptCost());
    }

    @Test
    @DisplayName("low costs are allowed in dev/test but refused in production")
    void productionMinimum() {
        ApplicationProperties weak = ApplicationProperties.of(Map.of("security.bcrypt-cost", "4"));

        assertEquals(4, SecurityConfig.from(weak, Environment.TEST).bcryptCost());
        assertThrows(ConfigurationException.class, () -> SecurityConfig.from(weak, Environment.PROD));
    }

    @Test
    @DisplayName("cost must be within 4..16")
    void range() {
        assertThrows(ConfigurationException.class, () -> new SecurityConfig(3));
        assertThrows(ConfigurationException.class, () -> new SecurityConfig(17));
    }
}
