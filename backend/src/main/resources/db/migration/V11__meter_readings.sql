-- =====================================================================
-- V11 - Shifts and nozzle meter readings (Phase 11C).
--
-- Each shift, the attendant reads every nozzle's totalizer when the
-- shift opens and again when it closes; closing - opening is what the
-- nozzle dispensed. The reading taken at opening is compared with where
-- the nozzle's totalizer was left (previous_reading): a gap is fuel that
-- went through the meter while nobody recorded it - a discrepancy.
-- Recorded sales per reading arrive with sales (Phase 13A).
--
-- Shifts are seeded here because readings reference them; shift
-- management (and attendance) follows in Phase 15A.
-- =====================================================================

CREATE TABLE shifts (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name             VARCHAR(50) NOT NULL CONSTRAINT shifts_name_key UNIQUE,
    start_time       TIME        NOT NULL,
    end_time         TIME        NOT NULL,
    -- A night shift from 22:00 to 06:00 ends the next calendar day.
    crosses_midnight BOOLEAN     GENERATED ALWAYS AS (end_time <= start_time) STORED,
    grace_minutes    SMALLINT    NOT NULL DEFAULT 10 CONSTRAINT shifts_grace_check CHECK (grace_minutes BETWEEN 0 AND 120),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT shifts_not_empty CHECK (end_time <> start_time)
);

INSERT INTO shifts (name, start_time, end_time) VALUES
    ('Morning', '06:00', '14:00'),
    ('Evening', '14:00', '22:00'),
    ('Night',   '22:00', '06:00');

CREATE TABLE nozzle_meter_readings (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nozzle_id          BIGINT        NOT NULL REFERENCES fuel_nozzles (id),
    shift_id           BIGINT        NOT NULL REFERENCES shifts (id),
    -- The business day the shift starts on (a night shift belongs to the day it begins).
    reading_date       DATE          NOT NULL,
    -- Where the nozzle's totalizer stood before this reading.
    previous_reading   NUMERIC(14,3) NOT NULL CONSTRAINT nozzle_meter_readings_previous_check CHECK (previous_reading >= 0),
    opening_reading    NUMERIC(14,3) NOT NULL,
    closing_reading    NUMERIC(14,3),
    opening_gap_litres NUMERIC(14,3) GENERATED ALWAYS AS (opening_reading - previous_reading) STORED,
    dispensed_litres   NUMERIC(14,3) GENERATED ALWAYS AS (closing_reading - opening_reading) STORED,
    opened_by          BIGINT        NOT NULL REFERENCES users (id),
    opened_at          TIMESTAMPTZ   NOT NULL,
    closed_by          BIGINT        REFERENCES users (id),
    closed_at          TIMESTAMPTZ,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    -- A totalizer only counts up.
    CONSTRAINT nozzle_meter_readings_opening_check CHECK (opening_reading >= previous_reading),
    CONSTRAINT nozzle_meter_readings_closing_check CHECK (closing_reading IS NULL OR closing_reading >= opening_reading),
    -- Closing reading, closer and time come together.
    CONSTRAINT nozzle_meter_readings_closed_together CHECK (
        (closing_reading IS NULL AND closed_by IS NULL AND closed_at IS NULL) OR
        (closing_reading IS NOT NULL AND closed_by IS NOT NULL AND closed_at IS NOT NULL)),
    CONSTRAINT nozzle_meter_readings_shift_key UNIQUE (nozzle_id, reading_date, shift_id)
);

-- At most one open reading per nozzle: a second "open" is a mistake, also under a race.
CREATE UNIQUE INDEX nozzle_meter_readings_one_open ON nozzle_meter_readings (nozzle_id) WHERE closing_reading IS NULL;
CREATE INDEX nozzle_meter_readings_date_idx ON nozzle_meter_readings (reading_date, shift_id);
-- The discrepancy report reads only rows with a gap.
CREATE INDEX nozzle_meter_readings_gap_idx ON nozzle_meter_readings (reading_date) WHERE opening_gap_litres <> 0;

INSERT INTO permissions (code, description) VALUES
    ('METER_READING_RECORD', 'Open and close nozzle meter readings for a shift'),
    ('METER_READING_READ',   'View meter readings and shifts'),
    ('METER_READING_REVIEW', 'Correct meter readings and review discrepancies');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'METER_READING_RECORD'),
            ('SUPER_ADMIN', 'METER_READING_READ'),
            ('SUPER_ADMIN', 'METER_READING_REVIEW'),
            ('ADMIN',       'METER_READING_RECORD'),
            ('ADMIN',       'METER_READING_READ'),
            ('ADMIN',       'METER_READING_REVIEW'),
            ('MANAGER',     'METER_READING_RECORD'),
            ('MANAGER',     'METER_READING_READ'),
            ('MANAGER',     'METER_READING_REVIEW'),
            -- Attendants read the meters, and need to see the nozzles they read.
            ('EMPLOYEE',    'METER_READING_RECORD'),
            ('EMPLOYEE',    'METER_READING_READ'),
            ('EMPLOYEE',    'DISPENSER_READ')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
