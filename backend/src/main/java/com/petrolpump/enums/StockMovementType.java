package com.petrolpump.enums;

import java.math.BigDecimal;

/**
 * Why a tank's stock changed; matches the latest {@code fuel_stock_transactions_type_check}.
 * Each type fixes the sign of the ledger quantity (mirrored by {@code fuel_stock_transactions_sign_check}).
 * Phases 12B and 13A add purchase receipts and sales.
 */
public enum StockMovementType {
    /** Stock found in the tank when it was registered; zero or more. */
    OPENING {
        @Override
        public boolean allowsSignOf(BigDecimal signedQuantity) {
            return signedQuantity.signum() >= 0;
        }
    },
    /** Fuel delivery received from a supplier (Phase 12B); positive. */
    PURCHASE {
        @Override
        public boolean allowsSignOf(BigDecimal signedQuantity) {
            return signedQuantity.signum() > 0;
        }
    },
    /** Fuel dispensed in a customer sale (Phase 13A); negative. */
    SALE {
        @Override
        public boolean allowsSignOf(BigDecimal signedQuantity) {
            return signedQuantity.signum() < 0;
        }
    },
    /** Stock returned to tank when a sale is cancelled (Phase 13C); positive. */
    SALE_REVERSAL {
        @Override
        public boolean allowsSignOf(BigDecimal signedQuantity) {
            return signedQuantity.signum() > 0;
        }
    },
    /** More fuel measured than the books show (temperature expansion, meter drift); positive. */
    ADJUSTMENT_GAIN {
        @Override
        public boolean allowsSignOf(BigDecimal signedQuantity) {
            return signedQuantity.signum() > 0;
        }
    },
    /** Less fuel measured than the books show (evaporation, leaks, theft); negative. */
    ADJUSTMENT_LOSS {
        @Override
        public boolean allowsSignOf(BigDecimal signedQuantity) {
            return signedQuantity.signum() < 0;
        }
    };

    /** Whether a ledger quantity with this sign is valid for the type (+ into the tank, - out of it). */
    public abstract boolean allowsSignOf(BigDecimal signedQuantity);

    /** A manual correction rather than a business event. */
    public boolean isAdjustment() {
        return this == ADJUSTMENT_GAIN || this == ADJUSTMENT_LOSS;
    }
}
