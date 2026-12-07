package com.petrolpump;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.Environment;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetrolPumpApplicationTest {

    private PetrolPumpApplication application;

    @BeforeEach
    void setUp() {
        application = new PetrolPumpApplication(
                new ApplicationInfo("PPMS", "test", Environment.TEST),
                new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 2, 10, 0, 0));
    }

    @Test
    @DisplayName("start marks the application as running")
    void startRuns() {
        application.start();

        assertTrue(application.isRunning());
    }

    @Test
    @DisplayName("starting twice is rejected")
    void doubleStartRejected() {
        application.start();

        assertThrows(IllegalStateException.class, application::start);
    }

    @Test
    @DisplayName("stop is idempotent and safe before start")
    void stopIsIdempotent() {
        assertDoesNotThrow(application::stop);

        application.start();
        application.stop();
        application.stop();

        assertFalse(application.isRunning());
    }

    @Test
    @DisplayName("builds from properties")
    void fromProperties() {
        PetrolPumpApplication app = PetrolPumpApplication.fromProperties(ApplicationProperties.of(Map.of(
                "app.name", "PPMS", "app.version", "0.1.0", "app.environment", "prod",
                "server.port", "9090")));

        assertEquals(Environment.PROD, app.applicationInfo().environment());
        assertEquals(9090, app.serverConfig().port());
    }

    @Test
    @DisplayName("invalid configuration fails fast")
    void invalidConfiguration() {
        assertThrows(ConfigurationException.class, () -> PetrolPumpApplication.fromProperties(
                ApplicationProperties.of(Map.of("app.version", "0.1.0"))));
    }
}
