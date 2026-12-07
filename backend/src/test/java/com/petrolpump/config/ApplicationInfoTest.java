package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApplicationInfoTest {

    @Test
    @DisplayName("builds from properties, defaulting environment to DEV")
    void buildsFromProperties() {
        ApplicationInfo info = ApplicationInfo.from(
                ApplicationProperties.of(Map.of("app.name", "PPMS", "app.version", "1.0.0")));

        assertEquals("PPMS", info.name());
        assertEquals("1.0.0", info.version());
        assertEquals(Environment.DEV, info.environment());
    }

    @Test
    @DisplayName("rejects a blank name")
    void rejectsBlankName() {
        assertThrows(ConfigurationException.class,
                () -> new ApplicationInfo(" ", "1.0.0", Environment.DEV));
    }

    @Test
    @DisplayName("records with equal components are equal")
    void valueEquality() {
        assertEquals(new ApplicationInfo("PPMS", "1.0", Environment.TEST),
                new ApplicationInfo("PPMS", "1.0", Environment.TEST));
    }
}
