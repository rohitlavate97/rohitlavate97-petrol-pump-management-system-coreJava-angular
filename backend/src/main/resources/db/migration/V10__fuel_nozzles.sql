-- =====================================================================
-- V10 - Fuel nozzles (Phase 11B).
--
-- A nozzle hangs on one dispenser and draws from exactly one tank; its
-- fuel is the tank's fuel (not stored twice). Nozzle numbers are unique
-- per dispenser among live nozzles. The totalizer starts at the opening
-- reading when the nozzle is fitted; meter readings (11C) move it on.
-- Dispenser permissions (V9) cover nozzles.
-- =====================================================================

CREATE TABLE fuel_nozzles (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    dispenser_id           BIGINT        NOT NULL REFERENCES dispensers (id),
    nozzle_number          SMALLINT      NOT NULL CONSTRAINT fuel_nozzles_number_range CHECK (nozzle_number BETWEEN 1 AND 99),
    tank_id                BIGINT        NOT NULL REFERENCES fuel_tanks (id),
    opening_meter_reading  NUMERIC(14,3) NOT NULL DEFAULT 0
                                         CONSTRAINT fuel_nozzles_opening_reading_check CHECK (opening_meter_reading >= 0),
    current_meter_reading  NUMERIC(14,3) NOT NULL DEFAULT 0,
    status                 VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE'
                                         CONSTRAINT fuel_nozzles_status_check CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE')),
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted_at             TIMESTAMPTZ,
    -- A totalizer only counts up.
    CONSTRAINT fuel_nozzles_meter_not_below_opening CHECK (current_meter_reading >= opening_meter_reading)
);

CREATE UNIQUE INDEX fuel_nozzles_number_key ON fuel_nozzles (dispenser_id, nozzle_number) WHERE deleted_at IS NULL;
-- "Does a live nozzle draw from this tank?" (tank delete / fuel change) and the tankId filter.
CREATE INDEX fuel_nozzles_tank_idx ON fuel_nozzles (tank_id) WHERE deleted_at IS NULL;
