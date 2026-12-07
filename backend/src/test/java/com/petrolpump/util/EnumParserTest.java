package com.petrolpump.util;

import com.petrolpump.enums.ExecutorType;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnumParserTest {

    @Test
    @DisplayName("parses any enum case-insensitively")
    void parses() {
        assertEquals(ExecutorType.VIRTUAL, EnumParser.parse(ExecutorType.class, " virtual "));
    }

    @Test
    @DisplayName("error message names the enum type and the accepted values")
    void unknown() {
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> EnumParser.parse(ExecutorType.class, "green"));

        assertTrue(ex.getMessage().contains("ExecutorType"));
        assertTrue(ex.getMessage().contains("PLATFORM"));
    }
}
