-- =====================================================================
-- V7 - Tank calibration charts (dip in millimetres -> volume in litres)
-- plus the calibration permission (mirrors Permission / RolePermissions).
--
-- A chart is replaced as a whole (delete + insert in one transaction);
-- the application validates it as a unit (strictly increasing dips and
-- volumes). Row-level checks below guard what one row can guarantee.
-- =====================================================================

CREATE TABLE tank_calibrations (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tank_id       BIGINT         NOT NULL REFERENCES fuel_tanks (id),
    dip_mm        NUMERIC(7, 1)  NOT NULL CONSTRAINT tank_calibrations_dip_check CHECK (dip_mm >= 0),
    volume_litres NUMERIC(12, 3) NOT NULL CONSTRAINT tank_calibrations_volume_check CHECK (volume_litres >= 0),
    CONSTRAINT tank_calibrations_tank_dip_key UNIQUE (tank_id, dip_mm)
);
-- The unique constraint's index (tank_id, dip_mm) also serves "chart of tank X, ordered by dip".

INSERT INTO permissions (code, description) VALUES
    ('TANK_CALIBRATE', 'Replace the dip-to-volume calibration chart of a fuel tank');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'TANK_CALIBRATE'),
            ('ADMIN',       'TANK_CALIBRATE'),
            ('MANAGER',     'TANK_CALIBRATE')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
