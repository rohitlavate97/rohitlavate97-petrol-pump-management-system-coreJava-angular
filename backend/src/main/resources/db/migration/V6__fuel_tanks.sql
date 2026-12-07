-- =====================================================================
-- V6 - Fuel tanks and the stock ledger, plus tank permissions.
--
-- fuel_stock_transactions is the source of truth for stock: every change
-- to fuel_tanks.current_stock_litres is written together with a ledger row
-- in the same transaction (opening stock in 10A; purchases, sales and
-- adjustments in later phases). current_stock_litres is the fast, lockable
-- copy; reports reconcile both.
-- =====================================================================

CREATE TABLE fuel_tanks (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Business identifier painted on the tank, e.g. T1, T2-DSL; stored upper-case.
    tank_number          VARCHAR(20)    NOT NULL CONSTRAINT fuel_tanks_number_upper CHECK (tank_number = upper(tank_number)),
    fuel_category_id     BIGINT         NOT NULL REFERENCES fuel_categories (id),
    -- Litres with three decimals (millilitre precision), like the meters.
    capacity_litres      NUMERIC(12, 3) NOT NULL CONSTRAINT fuel_tanks_capacity_positive CHECK (capacity_litres > 0),
    current_stock_litres NUMERIC(12, 3) NOT NULL DEFAULT 0,
    min_threshold_litres NUMERIC(12, 3) NOT NULL DEFAULT 0,
    status               VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE'
                                        CONSTRAINT fuel_tanks_status_check CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE')),
    created_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ    NOT NULL DEFAULT now(),
    deleted_at           TIMESTAMPTZ,
    -- The physical invariant, enforced by the database whatever the code does.
    CONSTRAINT fuel_tanks_stock_within_capacity CHECK (current_stock_litres >= 0 AND current_stock_litres <= capacity_litres),
    CONSTRAINT fuel_tanks_threshold_below_capacity CHECK (min_threshold_litres >= 0 AND min_threshold_litres < capacity_litres)
);

CREATE UNIQUE INDEX fuel_tanks_number_key ON fuel_tanks (tank_number) WHERE deleted_at IS NULL;
-- "Is this fuel category used by a tank?" and listing tanks per fuel.
CREATE INDEX fuel_tanks_category_idx ON fuel_tanks (fuel_category_id) WHERE deleted_at IS NULL;

-- Append-only stock ledger. quantity is signed: + into the tank, - out of it.
CREATE TABLE fuel_stock_transactions (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tank_id                BIGINT         NOT NULL REFERENCES fuel_tanks (id),
    movement_type          VARCHAR(30)    NOT NULL
                                          CONSTRAINT fuel_stock_transactions_type_check CHECK (movement_type IN ('OPENING')),
    quantity_litres        NUMERIC(12, 3) NOT NULL,
    balance_after_litres   NUMERIC(12, 3) NOT NULL CONSTRAINT fuel_stock_transactions_balance_check CHECK (balance_after_litres >= 0),
    reason                 VARCHAR(255),
    created_by             BIGINT         REFERENCES users (id),
    created_at             TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX fuel_stock_transactions_tank_idx ON fuel_stock_transactions (tank_id, created_at DESC);

INSERT INTO permissions (code, description) VALUES
    ('TANK_READ',   'View fuel tanks, their stock and stock ledger'),
    ('TANK_MANAGE', 'Create, edit, change the status of and delete fuel tanks');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'TANK_READ'),
            ('SUPER_ADMIN', 'TANK_MANAGE'),
            ('ADMIN',       'TANK_READ'),
            ('ADMIN',       'TANK_MANAGE'),
            ('MANAGER',     'TANK_READ')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
