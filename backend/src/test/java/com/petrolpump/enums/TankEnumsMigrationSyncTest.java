package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Tank enums must match the CHECK constraints. Later migrations widen the movement types, so the
 * <em>last</em> definition across all migrations is the one that counts.
 */
class TankEnumsMigrationSyncTest {

    private static String allMigrations() throws IOException, URISyntaxException {
        var folder = TankEnumsMigrationSyncTest.class.getClassLoader().getResource("db/migration");
        assertNotNull(folder);
        StringBuilder sql = new StringBuilder();
        try (Stream<Path> files = Files.list(Path.of(folder.toURI()))) {
            for (Path file : files.sorted((a, b) -> Integer.compare(version(a), version(b))).toList()) {
                sql.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
            }
        }
        return sql.toString();
    }

    /** Numeric order: V10 after V9 (a plain string sort would put it after V1). */
    private static int version(Path file) {
        return Integer.parseInt(file.getFileName().toString().replaceAll("^V(\\d+)__.*$", "$1"));
    }

    private static Set<String> lastCheckValues(String constraint, String column) throws Exception {
        Matcher matcher = Pattern.compile(constraint + "\\s+CHECK\\s*\\(\\s*" + column + "\\s+IN\\s*\\(([^)]*)\\)\\)").matcher(allMigrations());
        String last = null;
        while (matcher.find()) {
            last = matcher.group(1);
        }
        assertNotNull(last, constraint + " not found");
        return Arrays.stream(last.split(",")).map(v -> v.strip().replace("'", "")).collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> names(Class<? extends Enum<?>> type) {
        return Arrays.stream(type.getEnumConstants()).map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    @DisplayName("TankStatus matches fuel_tanks_status_check")
    void tankStatus() throws Exception {
        assertEquals(names(TankStatus.class), lastCheckValues("fuel_tanks_status_check", "status"));
    }

    @Test
    @DisplayName("StockMovementType matches the latest fuel_stock_transactions_type_check")
    void movementTypes() throws Exception {
        assertEquals(names(StockMovementType.class), lastCheckValues("fuel_stock_transactions_type_check", "movement_type"));
    }
}
