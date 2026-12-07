package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Java enums and SQL must agree: an enum constant missing from the database (or the reverse)
 * would only fail at runtime. These tests read the migration file, so they need no database.
 */
class IdentityEnumsMigrationSyncTest {

    private static String v2() throws IOException {
        try (InputStream in = IdentityEnumsMigrationSyncTest.class.getClassLoader()
                .getResourceAsStream("db/migration/V2__identity_and_access.sql")) {
            assertNotNull(in, "V2 migration must be on the classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Set<String> names(Class<? extends Enum<?>> type) {
        return Arrays.stream(type.getEnumConstants()).map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    @DisplayName("every RoleCode is seeded by V2, and V2 seeds no other role")
    void rolesMatchSeed() throws IOException {
        String sql = v2();
        String seed = sql.substring(sql.indexOf("INSERT INTO roles"));
        Set<String> seeded = new TreeSet<>();
        Matcher matcher = Pattern.compile("\\(\\s*'([A-Z_]+)'").matcher(seed);
        while (matcher.find()) {
            seeded.add(matcher.group(1));
        }

        assertEquals(names(RoleCode.class), seeded);
    }

    @Test
    @DisplayName("UserStatus matches the users_status_check constraint")
    void statusesMatchCheckConstraint() throws IOException {
        Matcher matcher = Pattern.compile("users_status_check CHECK \\(status IN \\(([^)]*)\\)\\)").matcher(v2());
        assertTrue(matcher.find(), "users_status_check not found");
        Set<String> allowed = Arrays.stream(matcher.group(1).split(","))
                .map(value -> value.strip().replace("'", ""))
                .collect(Collectors.toCollection(TreeSet::new));

        assertEquals(names(UserStatus.class), allowed);
    }

    @Test
    @DisplayName("only ACTIVE accounts can log in")
    void canLogIn() {
        assertTrue(UserStatus.ACTIVE.canLogIn());
        assertFalse(UserStatus.LOCKED.canLogIn());
        assertFalse(UserStatus.DISABLED.canLogIn());
    }
}
