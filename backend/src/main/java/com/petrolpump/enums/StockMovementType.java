package com.petrolpump.enums;

/**
 * Why a tank's stock changed; matches the latest {@code fuel_stock_transactions_type_check}.
 * Phases 10C, 12B and 13A add adjustments, purchase receipts and sales.
 */
public enum StockMovementType {
    /** Stock found in the tank when it was registered. */
    OPENING
}
