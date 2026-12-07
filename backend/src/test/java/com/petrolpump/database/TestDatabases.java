package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;

import javax.sql.DataSource;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/** Database factories for tests that build the full application without PostgreSQL. */
public final class TestDatabases {

    private TestDatabases() {
    }

    /**
     * A factory whose database answers like a healthy PostgreSQL with data: connections are valid,
     * and <b>every query returns one row whose columns read as 1</b> - enough for startup checks
     * such as "is there an active SUPER_ADMIN?" (yes) without a real database. Counts closes.
     */
    public static final class Healthy implements DatabaseFactory {
        private final AtomicInteger closes = new AtomicInteger();

        @Override
        public Database open(DatabaseConfig config) {
            return new Database(proxy(DataSource.class, (self, method, args) -> switch (method.getName()) {
                case "getConnection" -> connection();
                default -> defaultValue(method.getReturnType());
            }), closes::incrementAndGet);
        }

        public int closes() {
            return closes.get();
        }
    }

    private static Connection connection() {
        return proxy(Connection.class, (self, method, args) -> switch (method.getName()) {
            case "isValid", "getAutoCommit" -> true;
            case "prepareStatement" -> statement();
            case "getTransactionIsolation" -> Connection.TRANSACTION_READ_COMMITTED;
            default -> defaultValue(method.getReturnType());
        });
    }

    private static PreparedStatement statement() {
        return proxy(PreparedStatement.class, (self, method, args) -> switch (method.getName()) {
            case "executeQuery", "getGeneratedKeys" -> oneRowOfOnes();
            case "executeUpdate" -> 1;
            case "executeBatch" -> new int[0];
            default -> defaultValue(method.getReturnType());
        });
    }

    private static ResultSet oneRowOfOnes() {
        boolean[] consumed = new boolean[1];
        return proxy(ResultSet.class, (self, method, args) -> switch (method.getName()) {
            case "next" -> {
                boolean hasRow = !consumed[0];
                consumed[0] = true;
                yield hasRow;
            }
            case "getLong" -> 1L;
            case "getInt" -> 1;
            default -> defaultValue(method.getReturnType());
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(TestDatabases.class.getClassLoader(), new Class<?>[] {type}, handler);
    }

    /** A proxy must return exactly the boxed primitive type: Integer 0 for a short method would fail. */
    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0f;
        }
        return 0d;
    }

    public static Healthy healthy() {
        return new Healthy();
    }

    /**
     * Configuration for the opt-in PostgreSQL integration tests: {@code PPMS_TEST_DB_URL}, with
     * user and password defaulting to the Docker Compose values.
     */
    public static DatabaseConfig postgresFromEnvironment() {
        return new DatabaseConfig(
                System.getenv("PPMS_TEST_DB_URL"),
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_USERNAME"), "ppms"),
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_PASSWORD"), "ppms_dev_password"),
                4, 1, Duration.ofSeconds(5), true);
    }
}
