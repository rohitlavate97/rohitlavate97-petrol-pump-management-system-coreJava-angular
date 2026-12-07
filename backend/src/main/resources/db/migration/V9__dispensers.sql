-- =====================================================================
-- V9 - Dispensers (Phase 11A).
--
-- A dispenser is the machine on the forecourt island; its nozzles (11B)
-- each draw from one tank. Soft-deleted like tanks: the code and serial
-- number become free again, history (readings, sales) keeps its keys.
-- =====================================================================

CREATE TABLE dispensers (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Business identifier painted on the machine, e.g. D1, ISLAND-2; stored upper-case.
    code          VARCHAR(20)  NOT NULL CONSTRAINT dispensers_code_upper CHECK (code = upper(code)),
    name          VARCHAR(100) NOT NULL CONSTRAINT dispensers_name_not_blank CHECK (length(btrim(name)) > 0),
    make          VARCHAR(100),
    -- Manufacturer's serial number, stored upper-case so "ab-12" and "AB-12" are one machine.
    serial_number VARCHAR(60)  CONSTRAINT dispensers_serial_upper CHECK (serial_number = upper(serial_number)),
    installed_on  DATE,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                               CONSTRAINT dispensers_status_check CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE')),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at    TIMESTAMPTZ
);

CREATE UNIQUE INDEX dispensers_code_key ON dispensers (code) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX dispensers_serial_number_key ON dispensers (serial_number)
    WHERE deleted_at IS NULL AND serial_number IS NOT NULL;

INSERT INTO permissions (code, description) VALUES
    ('DISPENSER_READ',   'View dispensers and their nozzles'),
    ('DISPENSER_MANAGE', 'Create, edit and delete dispensers and their nozzles'),
    ('DISPENSER_STATUS', 'Put dispensers and nozzles into or out of service (maintenance)');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'DISPENSER_READ'),
            ('SUPER_ADMIN', 'DISPENSER_MANAGE'),
            ('SUPER_ADMIN', 'DISPENSER_STATUS'),
            ('ADMIN',       'DISPENSER_READ'),
            ('ADMIN',       'DISPENSER_MANAGE'),
            ('ADMIN',       'DISPENSER_STATUS'),
            ('MANAGER',     'DISPENSER_READ'),
            ('MANAGER',     'DISPENSER_STATUS')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
