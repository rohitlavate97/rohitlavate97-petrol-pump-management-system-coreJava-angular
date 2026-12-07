package com.petrolpump.config;

import com.petrolpump.exception.ConfigurationException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The first SUPER_ADMIN, from {@code PPMS_BOOTSTRAP_ADMIN_USERNAME}, {@code _EMAIL},
 * {@code _PASSWORD} and {@code _FULL_NAME}. All four or none: a partial set is a mistake.
 */
public record BootstrapAdminConfig(String username, String email, String password, String fullName) {

    private static final String PREFIX = "bootstrap.admin.";

    /**
     * @return empty when none of the settings is given
     * @throws ConfigurationException if only some are given
     */
    public static Optional<BootstrapAdminConfig> from(ApplicationProperties properties) {
        String username = value(properties, "username");
        String email = value(properties, "email");
        String password = value(properties, "password");
        String fullName = value(properties, "full-name");
        List<String> missing = new ArrayList<>();
        if (username == null) {
            missing.add(PREFIX + "username");
        }
        if (email == null) {
            missing.add(PREFIX + "email");
        }
        if (password == null) {
            missing.add(PREFIX + "password");
        }
        if (fullName == null) {
            missing.add(PREFIX + "full-name");
        }
        if (missing.size() == 4) {
            return Optional.empty();
        }
        if (!missing.isEmpty()) {
            throw new ConfigurationException("Incomplete SUPER_ADMIN bootstrap settings, missing: " + String.join(", ", missing));
        }
        return Optional.of(new BootstrapAdminConfig(username, email, password, fullName));
    }

    private static String value(ApplicationProperties properties, String key) {
        String value = properties.getString(PREFIX + key, "");
        return value.isBlank() ? null : value.strip();
    }

    @Override
    public String toString() {
        return "BootstrapAdminConfig[username=" + username + ", email=" + email + ", password=****, fullName=" + fullName + "]";
    }
}
