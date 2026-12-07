-- =====================================================================
-- V5 - Fuel categories and their price history, plus the module's
-- permissions (mirroring Permission / RolePermissions; sync-tested).
-- =====================================================================

CREATE TABLE fuel_categories (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Short business identifier, e.g. PETROL, DIESEL, XP95; stored upper-case.
    code            VARCHAR(20)    NOT NULL CONSTRAINT fuel_categories_code_upper CHECK (code = upper(code)),
    name            VARCHAR(60)    NOT NULL,
    description     VARCHAR(255),
    -- NUMERIC: exact decimal arithmetic for money (never floating point).
    price_per_litre NUMERIC(10, 2) NOT NULL CONSTRAINT fuel_categories_price_positive CHECK (price_per_litre > 0),
    active          BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    deleted_at      TIMESTAMPTZ
);

-- Unique among non-deleted categories; names case-insensitively ("Petrol" = "PETROL").
CREATE UNIQUE INDEX fuel_categories_code_key ON fuel_categories (code) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX fuel_categories_name_key ON fuel_categories (lower(name)) WHERE deleted_at IS NULL;

-- Append-only: every price a category has had, from its creation (old_price NULL) onwards.
CREATE TABLE fuel_price_history (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    fuel_category_id BIGINT         NOT NULL REFERENCES fuel_categories (id),
    old_price        NUMERIC(10, 2) CONSTRAINT fuel_price_history_old_positive CHECK (old_price > 0),
    new_price        NUMERIC(10, 2) NOT NULL CONSTRAINT fuel_price_history_new_positive CHECK (new_price > 0),
    effective_from   TIMESTAMPTZ    NOT NULL,
    changed_by       BIGINT         REFERENCES users (id),
    reason           VARCHAR(255)   NOT NULL,
    CONSTRAINT fuel_price_history_changed CHECK (old_price IS NULL OR old_price <> new_price)
);
CREATE INDEX fuel_price_history_category_idx ON fuel_price_history (fuel_category_id, effective_from DESC);

INSERT INTO permissions (code, description) VALUES
    ('FUEL_READ',               'View fuel categories and current prices'),
    ('FUEL_MANAGE',             'Create, edit, activate, re-price and delete fuel categories'),
    ('FUEL_PRICE_HISTORY_READ', 'View the price history of fuel categories');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'FUEL_READ'),
            ('SUPER_ADMIN', 'FUEL_MANAGE'),
            ('SUPER_ADMIN', 'FUEL_PRICE_HISTORY_READ'),
            ('ADMIN',       'FUEL_READ'),
            ('ADMIN',       'FUEL_MANAGE'),
            ('ADMIN',       'FUEL_PRICE_HISTORY_READ'),
            ('MANAGER',     'FUEL_READ'),
            ('MANAGER',     'FUEL_PRICE_HISTORY_READ'),
            ('EMPLOYEE',    'FUEL_READ')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
