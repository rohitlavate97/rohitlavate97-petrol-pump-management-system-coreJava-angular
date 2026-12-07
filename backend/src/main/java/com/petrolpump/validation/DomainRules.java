package com.petrolpump.validation;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Rules shared by several petrol-pump modules, so a price or a GSTIN is validated the same
 * way everywhere. Bounds are deliberately generous sanity limits, not business policy.
 */
public final class DomainRules {

    /** Stable machine codes such as {@code PETROL}, {@code HIGH_SPEED_DIESEL}, {@code T1}. */
    public static final Pattern CODE = Pattern.compile("[A-Z0-9_]{2,20}");

    /** Indian mobile numbers: 10 digits starting with 6-9 (no country code, no spaces). */
    public static final Pattern INDIAN_MOBILE = Pattern.compile("[6-9]\\d{9}");

    /**
     * GSTIN layout: state code (2 digits), PAN (5 letters, 4 digits, 1 letter), entity number
     * (1-9 or A-Z), the letter Z, and a check character.
     */
    public static final Pattern GSTIN = Pattern.compile("\\d{2}[A-Z]{5}\\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]");

    /** Pragmatic e-mail shape check; real verification is sending a mail. */
    public static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    static final BigDecimal MAX_PRICE_PER_LITRE = new BigDecimal("10000");
    static final BigDecimal MAX_LITRES = new BigDecimal("1000000");
    static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    private static final String BASE36 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private DomainRules() {
        throw new AssertionError("Utility class");
    }

    public static Rule<String> code() {
        return Rules.matches(CODE, "must be 2-20 characters: uppercase letters, digits or underscores");
    }

    /** Fuel price per litre in rupees: positive, paise precision. */
    public static Rule<BigDecimal> pricePerLitre() {
        return Rules.positive().and(Rules.maxDecimalPlaces(2)).and(Rules.max(MAX_PRICE_PER_LITRE));
    }

    /** Fuel volume in litres: positive, millilitre precision (matches NUMERIC(12,3)). */
    public static Rule<BigDecimal> litres() {
        return Rules.positive().and(Rules.maxDecimalPlaces(3)).and(Rules.max(MAX_LITRES));
    }

    /** A money amount in rupees: positive, paise precision. */
    public static Rule<BigDecimal> amount() {
        return Rules.positive().and(Rules.maxDecimalPlaces(2)).and(Rules.max(MAX_AMOUNT));
    }

    public static Rule<String> indianMobile() {
        return Rules.matches(INDIAN_MOBILE, "must be a 10-digit Indian mobile number starting with 6-9");
    }

    public static Rule<String> email() {
        return Rules.maxLength(254).and(Rules.matches(EMAIL, "must be a valid e-mail address"));
    }

    /** GSTIN: layout first, then the check character, each with its own message. */
    public static Rule<String> gstin() {
        return Rules.matches(GSTIN, "must be a 15-character GSTIN, e.g. 27AAPFU0939F1ZV")
                .and(Rule.of(DomainRules::hasValidGstinCheckCharacter, "has an invalid check character"));
    }

    /**
     * Verifies the 15th character of a GSTIN (Luhn mod 36): each of the first 14 characters is
     * mapped to 0-35 and multiplied alternately by 1 and 2; each product contributes its
     * base-36 digit sum ({@code product / 36 + product % 36}); the check value makes the total
     * a multiple of 36. This catches every single-character typo and most swaps of neighbours.
     */
    static boolean hasValidGstinCheckCharacter(String gstin) {
        if (gstin.length() != 15) {
            return false;
        }
        return gstin.charAt(14) == gstinCheckCharacter(gstin.substring(0, 14));
    }

    static char gstinCheckCharacter(String first14) {
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int value = BASE36.indexOf(first14.charAt(i));
            if (value < 0) {
                throw new IllegalArgumentException("Invalid GSTIN character: " + first14.charAt(i));
            }
            int product = value * (i % 2 == 0 ? 1 : 2);
            sum += product / 36 + product % 36;
        }
        return BASE36.charAt((36 - sum % 36) % 36);
    }
}
