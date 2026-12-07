package com.petrolpump.security;

import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Code and SQL must agree on permissions and on which role has which. Reads every migration (later
 * modules seed their own permissions), so it needs no database.
 */
class RolePermissionsMigrationSyncTest {

    private static final Pattern INSERT_PERMISSIONS = Pattern.compile("INSERT INTO permissions\\b[^;]*;", Pattern.DOTALL);
    private static final Pattern INSERT_ROLE_PERMISSIONS = Pattern.compile("INSERT INTO role_permissions\\b[^;]*;", Pattern.DOTALL);
    private static final Pattern PERMISSION_ROW = Pattern.compile("\\(\\s*'([A-Z_]+)'\\s*,");
    private static final Pattern PAIR = Pattern.compile("\\(\\s*'([A-Z_]+)'\\s*,\\s*'([A-Z_]+)'\\s*\\)");

    private static String allMigrations() throws IOException, URISyntaxException {
        URL folder = RolePermissionsMigrationSyncTest.class.getClassLoader().getResource("db/migration");
        assertNotNull(folder);
        StringBuilder sql = new StringBuilder();
        try (Stream<Path> files = Files.list(Path.of(folder.toURI()))) {
            for (Path file : files.sorted().toList()) {
                sql.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
            }
        }
        return sql.toString().replaceAll("(?m)--.*$", "");   // comments mention SQL too
    }

    @Test
    @DisplayName("every Permission is seeded, and nothing else")
    void permissions() throws Exception {
        Set<String> seeded = new TreeSet<>();
        Matcher statements = INSERT_PERMISSIONS.matcher(allMigrations());
        while (statements.find()) {
            Matcher rows = PERMISSION_ROW.matcher(statements.group());
            while (rows.find()) {
                seeded.add(rows.group(1));
            }
        }

        assertEquals(Arrays.stream(Permission.values()).map(Enum::name).collect(Collectors.toCollection(TreeSet::new)), seeded);
    }

    @Test
    @DisplayName("the seeded role-permission pairs equal RolePermissions exactly")
    void mapping() throws Exception {
        Set<String> seeded = new TreeSet<>();
        Matcher statements = INSERT_ROLE_PERMISSIONS.matcher(allMigrations());
        while (statements.find()) {
            Matcher pairs = PAIR.matcher(statements.group());
            while (pairs.find()) {
                seeded.add(pairs.group(1) + "->" + pairs.group(2));
            }
        }

        Set<String> expected = new TreeSet<>();
        for (Map.Entry<RoleCode, Set<Permission>> entry : RolePermissions.all().entrySet()) {
            entry.getValue().forEach(permission -> expected.add(entry.getKey() + "->" + permission));
        }
        assertEquals(expected, seeded);
    }
}
