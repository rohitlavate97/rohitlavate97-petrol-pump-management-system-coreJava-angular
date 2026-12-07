package com.petrolpump.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;

/**
 * A fuel the station sells (table {@code fuel_categories}): code, name, current price per litre.
 *
 * <p>Prices are normalized to scale 2 ({@code 105.5} → {@code 105.50}) and compared with
 * {@code compareTo}, never {@code equals}: {@code BigDecimal.equals} also compares scale, so
 * {@code 105.5} and {@code 105.50} would be "different prices".
 */
public final class FuelCategory extends BaseEntity {

    public static final int PRICE_SCALE = 2;

    private String code;
    private String name;
    private String description;
    private BigDecimal pricePerLitre;
    private boolean active = true;

    public FuelCategory(String code, String name, String description, BigDecimal pricePerLitre) {
        changeDetails(code, name, description);
        this.pricePerLitre = normalizePrice(pricePerLitre);
    }

    /** Copy for repositories that hand out copies. */
    public FuelCategory(FuelCategory source) {
        super(source);
        this.code = source.code;
        this.name = source.name;
        this.description = source.description;
        this.pricePerLitre = source.pricePerLitre;
        this.active = source.active;
    }

    public static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code must not be blank");
        }
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /**
     * @throws IllegalArgumentException for null, non-positive or more than two decimal places
     *         (rounding a price silently would change it)
     */
    public static BigDecimal normalizePrice(BigDecimal price) {
        Objects.requireNonNull(price, "price");
        if (price.signum() <= 0) {
            throw new IllegalArgumentException("price must be positive");
        }
        try {
            return price.setScale(PRICE_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("price must have at most " + PRICE_SCALE + " decimal places", e);
        }
    }

    public void changeDetails(String newCode, String newName, String newDescription) {
        if (newName == null || newName.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        this.code = normalizeCode(newCode);
        this.name = newName.strip();
        this.description = newDescription == null || newDescription.isBlank() ? null : newDescription.strip();
    }

    /**
     * @return the previous price
     * @throws IllegalArgumentException if the new price equals the current one (by value)
     */
    public BigDecimal changePrice(BigDecimal newPrice) {
        BigDecimal normalized = normalizePrice(newPrice);
        if (normalized.compareTo(pricePerLitre) == 0) {
            throw new IllegalArgumentException("new price equals the current price");
        }
        BigDecimal old = pricePerLitre;
        this.pricePerLitre = normalized;
        return old;
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
    }

    public BigDecimal pricePerLitre() {
        return pricePerLitre;
    }

    public boolean isActive() {
        return active;
    }

    /** For {@link FuelCategoryRestorer}. */
    void restoreActive(boolean value) {
        this.active = value;
    }
}
