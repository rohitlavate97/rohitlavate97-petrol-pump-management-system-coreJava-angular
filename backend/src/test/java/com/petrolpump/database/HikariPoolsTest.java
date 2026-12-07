package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;
import com.zaxxer.hikari.HikariConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HikariPoolsTest {

    @Test
    @DisplayName("maps every setting onto HikariCP and fails fast on startup")
    void mapping() {
        DatabaseConfig config = new DatabaseConfig("jdbc:postgresql://db:5432/ppms", "ppms", "pw",
                12, 3, Duration.ofSeconds(4), true);

        HikariConfig hikari = HikariPools.hikariConfig(config);

        assertEquals("ppms-pool", hikari.getPoolName());
        assertEquals("jdbc:postgresql://db:5432/ppms", hikari.getJdbcUrl());
        assertEquals("ppms", hikari.getUsername());
        assertEquals("pw", hikari.getPassword());
        assertEquals(12, hikari.getMaximumPoolSize());
        assertEquals(3, hikari.getMinimumIdle());
        assertEquals(4000L, hikari.getConnectionTimeout());
        assertEquals(4000L, hikari.getInitializationFailTimeout());
        assertEquals(1_800_000L, hikari.getMaxLifetime());
    }
}
