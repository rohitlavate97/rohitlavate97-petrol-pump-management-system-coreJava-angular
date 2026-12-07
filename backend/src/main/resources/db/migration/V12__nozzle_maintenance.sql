-- =====================================================================
-- V12 - Nozzle maintenance logs (Phase 11D).
--
-- Records maintenance work on individual nozzles. Starting a log puts
-- the nozzle into MAINTENANCE (refused while a shift meter reading is
-- open); completing it captures completion time and cost (NUMERIC(12,2))
-- and may return the nozzle to ACTIVE. At most one maintenance log per
-- nozzle may be IN_PROGRESS at a time. Reuses DISPENSER_READ and
-- DISPENSER_STATUS permissions from V9.
-- =====================================================================

CREATE TABLE nozzle_maintenance_logs (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nozzle_id        BIGINT        NOT NULL REFERENCES fuel_nozzles (id),
    maintenance_type VARCHAR(30)   NOT NULL
                                   CONSTRAINT nozzle_maintenance_logs_type_check CHECK (maintenance_type IN ('CALIBRATION', 'CLEANING', 'INSPECTION', 'PREVENTIVE', 'REPAIR', 'REPLACEMENT')),
    description      VARCHAR(500)  NOT NULL
                                   CONSTRAINT nozzle_maintenance_logs_description_not_blank CHECK (length(btrim(description)) > 0),
    status           VARCHAR(20)   NOT NULL DEFAULT 'IN_PROGRESS'
                                   CONSTRAINT nozzle_maintenance_logs_status_check CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    started_at       TIMESTAMPTZ   NOT NULL,
    completed_at     TIMESTAMPTZ,
    cancelled_at     TIMESTAMPTZ,
    cost             NUMERIC(12,2) CONSTRAINT nozzle_maintenance_logs_cost_check CHECK (cost IS NULL OR cost >= 0),
    performed_by     VARCHAR(100)  CONSTRAINT nozzle_maintenance_logs_performed_by_not_blank CHECK (performed_by IS NULL OR length(btrim(performed_by)) > 0),
    notes            VARCHAR(500)  CONSTRAINT nozzle_maintenance_logs_notes_not_blank CHECK (notes IS NULL OR length(btrim(notes)) > 0),
    started_by       BIGINT        NOT NULL REFERENCES users (id),
    completed_by     BIGINT        REFERENCES users (id),
    cancelled_by     BIGINT        REFERENCES users (id),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT nozzle_maintenance_logs_time_order_check CHECK (
        (completed_at IS NULL OR completed_at >= started_at) AND
        (cancelled_at IS NULL OR cancelled_at >= started_at)),
    -- Each lifecycle state carries a strict set of fields.
    CONSTRAINT nozzle_maintenance_logs_state_check CHECK (
        (status = 'IN_PROGRESS' AND completed_at IS NULL     AND completed_by IS NULL     AND cost IS NULL     AND cancelled_at IS NULL     AND cancelled_by IS NULL) OR
        (status = 'COMPLETED'   AND completed_at IS NOT NULL AND completed_by IS NOT NULL AND cost IS NOT NULL AND cancelled_at IS NULL     AND cancelled_by IS NULL) OR
        (status = 'CANCELLED'   AND completed_at IS NULL     AND completed_by IS NULL     AND cost IS NULL     AND cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL))
);

-- At most one open maintenance log per nozzle, enforced even under concurrent requests.
CREATE UNIQUE INDEX nozzle_maintenance_logs_one_open ON nozzle_maintenance_logs (nozzle_id) WHERE status = 'IN_PROGRESS';
-- Supports per-nozzle history and cross-nozzle date-range scans.
CREATE INDEX nozzle_maintenance_logs_nozzle_idx ON nozzle_maintenance_logs (nozzle_id, started_at DESC);
CREATE INDEX nozzle_maintenance_logs_started_idx ON nozzle_maintenance_logs (started_at DESC);
