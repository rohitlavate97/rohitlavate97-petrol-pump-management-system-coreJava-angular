package com.petrolpump.config;

import com.petrolpump.exception.ConfigurationException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * Immutable view of the resolved application configuration.
 *
 * <p>Resolution order (later sources win):
 * <ol>
 *   <li>{@code application.properties} on the classpath - declares every supported key</li>
 *   <li>Environment variable {@code PPMS_<KEY>} - key upper-cased, every non-alphanumeric
 *       character replaced by {@code _} (e.g. {@code server.port -> PPMS_SERVER_PORT})</li>
 *   <li>JVM system property with the same key (e.g. {@code -Dserver.port=9090})</li>
 * </ol>
 *
 * <p>Only keys declared in the properties file can be overridden. This keeps the file as the
 * single, documented list of settings and stops unrelated environment variables or JVM
 * properties ({@code java.version}, {@code PATH}, ...) from leaking into the configuration.
 *
 * <p>Values are never exposed through {@link #toString()} so secrets cannot end up in logs.
 */
public final class ApplicationProperties {

    /** Default classpath resource holding the application configuration. */
    public static final String DEFAULT_RESOURCE = "application.properties";

    /** Prefix that namespaces this application's environment variables. */
    static final String ENV_PREFIX = "PPMS_";

    private final Map<String, String> values;

    private ApplicationProperties(Map<String, String> values) {
        // Defensive, unmodifiable copy: the object can be shared freely across threads.
        this.values = Map.copyOf(values);
    }

    /** Loads the default resource and applies overrides from the real environment. */
    public static ApplicationProperties load() {
        return load(DEFAULT_RESOURCE, System.getenv(), System.getProperties());
    }

    /**
     * Loads {@code resourceName} from the classpath and applies overrides.
     * Package-private so tests can inject a fake environment and system properties.
     */
    static ApplicationProperties load(String resourceName,
                                      Map<String, String> environment,
                                      Properties systemProperties) {
        Objects.requireNonNull(resourceName, "resourceName");
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(systemProperties, "systemProperties");

        Properties fileProperties = readClasspathResource(resourceName);

        Map<String, String> resolved = new LinkedHashMap<>();
        for (String key : fileProperties.stringPropertyNames()) {
            resolved.put(key, fileProperties.getProperty(key).strip());
        }

        resolved.replaceAll((key, fileValue) -> {
            String envValue = environment.get(toEnvironmentVariableName(key));
            String value = envValue != null ? envValue : fileValue;
            return systemProperties.getProperty(key, value).strip();
        });

        return new ApplicationProperties(resolved);
    }

    /** Creates configuration directly from a map (tests and programmatic setups). */
    public static ApplicationProperties of(Map<String, String> values) {
        Objects.requireNonNull(values, "values");
        return new ApplicationProperties(values);
    }

    /** Maps a property key to its environment variable name, e.g. {@code server.thread-pool-size -> PPMS_SERVER_THREAD_POOL_SIZE}. */
    static String toEnvironmentVariableName(String key) {
        StringBuilder name = new StringBuilder(ENV_PREFIX.length() + key.length());
        name.append(ENV_PREFIX);
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            name.append(Character.isLetterOrDigit(c) ? Character.toUpperCase(c) : '_');
        }
        return name.toString();
    }

    /** Returns the value for {@code key}, or empty when the key is absent or blank. */
    public Optional<String> get(String key) {
        return Optional.ofNullable(values.get(key)).filter(value -> !value.isEmpty());
    }

    public String getRequired(String key) {
        return get(key).orElseThrow(
                () -> new ConfigurationException("Missing required configuration property: " + key));
    }

    public String getString(String key, String defaultValue) {
        return get(key).orElse(defaultValue);
    }

    public int getRequiredInt(String key) {
        return parseInt(key, getRequired(key));
    }

    public int getInt(String key, int defaultValue) {
        return get(key).map(value -> parseInt(key, value)).orElse(defaultValue);
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        return get(key).map(value -> parseBoolean(key, value)).orElse(defaultValue);
    }

    /**
     * Comma-separated list, e.g. {@code a, b ,c -> [a, b, c]}; blank items are dropped.
     * Returns {@code defaultValue} when the key is absent or blank.
     */
    public List<String> getList(String key, List<String> defaultValue) {
        return get(key)
                .map(value -> Arrays.stream(value.split(","))
                        .map(String::strip)
                        .filter(item -> !item.isEmpty())
                        .toList())
                .orElse(defaultValue);
    }

    public long getLong(String key, long defaultValue) {
        return get(key).map(value -> {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException e) {
                throw new ConfigurationException("Property '" + key + "' must be an integer but was '" + value + "'", e);
            }
        }).orElse(defaultValue);
    }

    public boolean contains(String key) {
        return values.containsKey(key);
    }

    /** Sorted, read-only set of all configured keys (useful for diagnostics). */
    public Set<String> keys() {
        return Collections.unmodifiableSet(new TreeSet<>(values.keySet()));
    }

    @Override
    public String toString() {
        // Keys only: values may contain passwords or signing keys.
        return "ApplicationProperties" + keys();
    }

    private static Properties readClasspathResource(String resourceName) {
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = ApplicationProperties.class.getClassLoader();
        }

        InputStream input = classLoader.getResourceAsStream(resourceName);
        if (input == null) {
            throw new ConfigurationException("Configuration resource not found on classpath: " + resourceName);
        }

        // try-with-resources closes the reader, and with it the underlying stream,
        // even when Properties.load throws.
        try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            Properties properties = new Properties();
            properties.load(reader);
            return properties;
        } catch (IOException e) {
            throw new ConfigurationException("Failed to read configuration resource: " + resourceName, e);
        }
    }

    private static int parseInt(String key, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new ConfigurationException(
                    "Property '" + key + "' must be an integer but was '" + value + "'", e);
        }
    }

    private static boolean parseBoolean(String key, String value) {
        // Boolean.parseBoolean("ture") silently returns false; be strict instead.
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new ConfigurationException(
                    "Property '" + key + "' must be 'true' or 'false' but was '" + value + "'");
        };
    }
}
