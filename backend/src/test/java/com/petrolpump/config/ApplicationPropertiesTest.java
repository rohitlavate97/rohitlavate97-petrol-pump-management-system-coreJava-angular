package com.petrolpump.config;

import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationPropertiesTest {

    private static final String SAMPLE = "config/sample.properties";

    private static ApplicationProperties loadSample(Map<String, String> env, Properties sysProps) {
        return ApplicationProperties.load(SAMPLE, env, sysProps);
    }

    private static ApplicationProperties loadSample() {
        return loadSample(Map.of(), new Properties());
    }

    @Test
    @DisplayName("reads values from the classpath properties file")
    void readsValuesFromFile() {
        ApplicationProperties props = loadSample();

        assertEquals("PPMS Test", props.getRequired("app.name"));
        assertEquals(18080, props.getRequiredInt("server.port"));
        assertTrue(props.getBoolean("feature.enabled", false));
    }

    @Test
    @DisplayName("strips surrounding whitespace from values")
    void stripsWhitespace() {
        assertEquals("spaced out", loadSample().getRequired("padded.value"));
    }

    @Test
    @DisplayName("environment variable overrides the file value")
    void environmentOverridesFile() {
        ApplicationProperties props = loadSample(Map.of("PPMS_SERVER_PORT", "9090"), new Properties());

        assertEquals(9090, props.getRequiredInt("server.port"));
    }

    @Test
    @DisplayName("system property overrides both environment and file")
    void systemPropertyOverridesEnvironment() {
        Properties sysProps = new Properties();
        sysProps.setProperty("server.port", "7070");

        ApplicationProperties props = loadSample(Map.of("PPMS_SERVER_PORT", "9090"), sysProps);

        assertEquals(7070, props.getRequiredInt("server.port"));
    }

    @Test
    @DisplayName("keys not declared in the file are ignored even if set in the environment")
    void undeclaredKeysAreIgnored() {
        Properties sysProps = new Properties();
        sysProps.setProperty("undeclared.key", "x");

        ApplicationProperties props = loadSample(Map.of("PPMS_OTHER_KEY", "y"), sysProps);

        assertFalse(props.contains("undeclared.key"));
        assertFalse(props.contains("other.key"));
    }

    @Test
    @DisplayName("blank values are treated as absent")
    void blankValueIsAbsent() {
        ApplicationProperties props = loadSample();

        assertTrue(props.get("blank.value").isEmpty());
        assertEquals("fallback", props.getString("blank.value", "fallback"));
        assertThrows(ConfigurationException.class, () -> props.getRequired("blank.value"));
    }

    @Test
    @DisplayName("defaults are used for missing keys")
    void defaultsForMissingKeys() {
        ApplicationProperties props = loadSample();

        assertEquals(42, props.getInt("missing.int", 42));
        assertEquals("d", props.getString("missing.string", "d"));
        assertFalse(props.getBoolean("missing.bool", false));
    }

    @Test
    @DisplayName("missing required key raises ConfigurationException naming the key")
    void missingRequiredKey() {
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> loadSample().getRequired("does.not.exist"));

        assertTrue(ex.getMessage().contains("does.not.exist"));
    }

    @Test
    @DisplayName("non-numeric integer value raises ConfigurationException")
    void invalidInteger() {
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> loadSample().getRequiredInt("not.a.number"));

        assertTrue(ex.getMessage().contains("not.a.number"));
    }

    @Test
    @DisplayName("boolean parsing is strict: typos are rejected, not read as false")
    void strictBoolean() {
        assertThrows(ConfigurationException.class,
                () -> loadSample().getBoolean("feature.typo", false));
    }

    @Test
    @DisplayName("missing classpath resource raises ConfigurationException")
    void missingResource() {
        assertThrows(ConfigurationException.class,
                () -> ApplicationProperties.load("nope.properties", Map.of(), new Properties()));
    }

    @Test
    @DisplayName("maps property keys to PPMS_ environment variable names")
    void environmentVariableNaming() {
        assertEquals("PPMS_SERVER_PORT", ApplicationProperties.toEnvironmentVariableName("server.port"));
        assertEquals("PPMS_SERVER_THREAD_POOL_SIZE",
                ApplicationProperties.toEnvironmentVariableName("server.thread-pool-size"));
    }

    @Test
    @DisplayName("toString never exposes values")
    void toStringHidesValues() {
        ApplicationProperties props = ApplicationProperties.of(Map.of("db.password", "s3cret"));

        assertTrue(props.toString().contains("db.password"));
        assertFalse(props.toString().contains("s3cret"));
    }

    @Test
    @DisplayName("lists are comma-separated, trimmed, without blanks; default when absent")
    void lists() {
        ApplicationProperties props = ApplicationProperties.of(Map.of("origins", " a , b,, c ", "blank", ""));

        assertEquals(java.util.List.of("a", "b", "c"), props.getList("origins", java.util.List.of()));
        assertEquals(java.util.List.of("d"), props.getList("blank", java.util.List.of("d")));
        assertEquals(java.util.List.of("d"), props.getList("missing", java.util.List.of("d")));
    }

    @Test
    @DisplayName("long values parse strictly")
    void longs() {
        ApplicationProperties props = ApplicationProperties.of(Map.of("big", "4000000000", "bad", "x"));

        assertEquals(4_000_000_000L, props.getLong("big", 0));
        assertEquals(7L, props.getLong("missing", 7));
        assertThrows(ConfigurationException.class, () -> props.getLong("bad", 0));
    }
}
