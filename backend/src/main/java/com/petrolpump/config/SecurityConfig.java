package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;

/**
 * Security settings. Phase 7C adds the JWT settings.
 *
 * @param bcryptCost BCrypt work factor: each +1 doubles hashing time (12 ≈ 250 ms on a modern
 *                   CPU - slow enough to make offline guessing expensive, fast enough for a login)
 */
public record SecurityConfig(int bcryptCost) {

    /** jBCrypt accepts 4..30; above 16 a single login would take tens of seconds. */
    public static final int MIN_COST = 4;
    public static final int MAX_COST = 16;
    public static final int MIN_PRODUCTION_COST = 10;

    public SecurityConfig {
        if (bcryptCost < MIN_COST || bcryptCost > MAX_COST) {
            throw new ConfigurationException("security.bcrypt-cost must be between " + MIN_COST + " and " + MAX_COST);
        }
    }

    /**
     * @throws ConfigurationException in production if the cost is below {@value #MIN_PRODUCTION_COST}
     *         (low costs are only for fast tests)
     */
    public static SecurityConfig from(ApplicationProperties properties, Environment environment) {
        SecurityConfig config = new SecurityConfig(properties.getInt("security.bcrypt-cost", 12));
        if (environment.isProduction() && config.bcryptCost() < MIN_PRODUCTION_COST) {
            throw new ConfigurationException("security.bcrypt-cost must be at least " + MIN_PRODUCTION_COST + " in production");
        }
        return config;
    }
}
