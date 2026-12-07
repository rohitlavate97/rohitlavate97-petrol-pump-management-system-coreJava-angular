-- =====================================================================
-- V8 - Stock adjustments (Phase 10C).
--
-- Widens the ledger's movement types with gains and losses found by
-- dipping (evaporation, temperature, meter drift, leaks), adds a sign
-- rule per type so a "loss" can never add fuel, and seeds STOCK_ADJUST
-- (mirrors Permission / RolePermissions).
--
-- Applied migrations are never edited: the type check is replaced here.
-- Later phases (purchase receipts, sales) replace both checks again.
-- =====================================================================

ALTER TABLE fuel_stock_transactions DROP CONSTRAINT fuel_stock_transactions_type_check;
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_type_check CHECK (movement_type IN ('OPENING', 'ADJUSTMENT_GAIN', 'ADJUSTMENT_LOSS'));

-- The direction of a movement follows from its type; quantity_litres is signed.
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_sign_check CHECK (
        (movement_type = 'OPENING'         AND quantity_litres >= 0) OR
        (movement_type = 'ADJUSTMENT_GAIN' AND quantity_litres > 0)  OR
        (movement_type = 'ADJUSTMENT_LOSS' AND quantity_litres < 0));

-- An adjustment must say why; the opening row already carries a reason.
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_adjustment_reason_check CHECK (
        movement_type NOT IN ('ADJUSTMENT_GAIN', 'ADJUSTMENT_LOSS') OR length(btrim(reason)) >= 3);

INSERT INTO permissions (code, description) VALUES
    ('STOCK_ADJUST', 'Record stock gains and losses found by dipping a fuel tank');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'STOCK_ADJUST'),
            ('ADMIN',       'STOCK_ADJUST'),
            ('MANAGER',     'STOCK_ADJUST')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
