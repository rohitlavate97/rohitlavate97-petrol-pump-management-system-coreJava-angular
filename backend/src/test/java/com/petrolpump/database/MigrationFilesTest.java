package com.petrolpump.database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the migration folder without a database: naming, contiguous versions and content.
 * A typo such as {@code V2_users.sql} (one underscore) would otherwise be silently ignored by
 * Flyway's default settings, or fail only at deployment.
 */
class MigrationFilesTest {

    private static final Pattern NAME = Pattern.compile("V(\\d+)__[a-z0-9_]+\\.sql");

    /**
     * In version order, as Flyway applies them - not by file name, where "V10__" sorts before
     * "V1__" ('0' < '_'). Files that don't match the naming rule go last (naming() reports them).
     */
    private static List<Path> migrationFiles() throws IOException, URISyntaxException {
        URL folder = MigrationFilesTest.class.getClassLoader().getResource("db/migration");
        assertNotNull(folder, "db/migration must be on the classpath");
        try (Stream<Path> files = Files.list(Path.of(folder.toURI()))) {
            return files.sorted(Comparator.comparingInt(MigrationFilesTest::version).thenComparing(Comparator.naturalOrder())).toList();
        }
    }

    private static int version(Path file) {
        Matcher matcher = NAME.matcher(file.getFileName().toString());
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : Integer.MAX_VALUE;
    }

    @Test
    @DisplayName("every file follows V<n>__<lower_snake>.sql")
    void naming() throws Exception {
        List<Path> files = migrationFiles();

        assertFalse(files.isEmpty());
        for (Path file : files) {
            assertTrue(NAME.matcher(file.getFileName().toString()).matches(), "bad migration name: " + file.getFileName());
        }
    }

    @Test
    @DisplayName("versions start at 1 and have no gaps or duplicates")
    void contiguousVersions() throws Exception {
        List<Integer> versions = migrationFiles().stream()
                .map(file -> NAME.matcher(file.getFileName().toString()))
                .filter(Matcher::matches)
                .map(matcher -> Integer.parseInt(matcher.group(1)))
                .sorted()
                .toList();

        for (int i = 0; i < versions.size(); i++) {
            assertEquals(i + 1, versions.get(i), "migration versions must be 1..n without gaps: " + versions);
        }
    }

    @Test
    @DisplayName("files are non-empty UTF-8 SQL with no destructive database-level statements")
    void content() throws Exception {
        for (Path file : migrationFiles()) {
            String sql = Files.readString(file, StandardCharsets.UTF_8);

            assertFalse(sql.isBlank(), file + " is empty");
            assertFalse(sql.toUpperCase(Locale.ROOT).contains("DROP DATABASE"), file + " drops a database");
            assertFalse(sql.toUpperCase(Locale.ROOT).contains("DROP SCHEMA"), file + " drops a schema");
        }
    }

    @Test
    @DisplayName("files are listed in version order, so V1 comes first even once V10 exists")
    void versionOrder() throws Exception {
        List<Path> files = migrationFiles();

        assertTrue(files.get(0).getFileName().toString().startsWith("V1__"), files.toString());
        for (int i = 1; i < files.size(); i++) {
            assertTrue(version(files.get(i - 1)) < version(files.get(i)), files.toString());
        }
    }

    @Test
    @DisplayName("V1 enables btree_gist, needed by later exclusion constraints")
    void baseline() throws Exception {
        String sql = Files.readString(migrationFiles().get(0), StandardCharsets.UTF_8);

        assertTrue(sql.contains("CREATE EXTENSION IF NOT EXISTS btree_gist"));
    }
}
