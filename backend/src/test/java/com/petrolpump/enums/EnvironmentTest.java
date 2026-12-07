package com.petrolpump.enums;

import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnvironmentTest {

    @Test
    @DisplayName("lookup is case-insensitive and ignores surrounding whitespace")
    void caseInsensitiveLookup() {
        assertEquals(Environment.DEV, Environment.fromValue("dev"));
        assertEquals(Environment.PROD, Environment.fromValue(" Prod "));
        assertEquals(Environment.TEST, Environment.fromValue("TEST"));
    }

    @Test
    @DisplayName("unknown value raises ConfigurationException listing accepted values")
    void unknownValue() {
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> Environment.fromValue("staging"));

        assertTrue(ex.getMessage().contains("DEV"));
    }

    @Test
    @DisplayName("only PROD is production")
    void productionFlag() {
        assertTrue(Environment.PROD.isProduction());
        assertFalse(Environment.DEV.isProduction());
    }
}
