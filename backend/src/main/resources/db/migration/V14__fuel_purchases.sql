-- =====================================================================
-- V14 - Fuel purchases and stock ledger widening (Phase 12B).
--
-- Records received fuel deliveries with invoice, tax, tank receipt, and
-- supplier payment status. Adds reference_type/reference_id to
-- fuel_stock_transactions and widens movement_type with PURCHASE.
-- =====================================================================

CREATE TABLE fuel_purchases (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id       BIGINT        NOT NULL REFERENCES suppliers (id),
    purchase_order_id BIGINT        REFERENCES purchase_orders (id),
    fuel_category_id  BIGINT        NOT NULL REFERENCES fuel_categories (id),
    tank_id           BIGINT        NOT NULL REFERENCES fuel_tanks (id),
    invoice_number    VARCHAR(50)   NOT NULL CONSTRAINT fuel_purchases_invoice_upper CHECK (invoice_number = upper(invoice_number)),
    invoice_date      DATE          NOT NULL,
    quantity_litres   NUMERIC(12,3) NOT NULL CONSTRAINT fuel_purchases_qty_check CHECK (quantity_litres > 0),
    unit_price        NUMERIC(10,2) NOT NULL CONSTRAINT fuel_purchases_price_check CHECK (unit_price > 0),
    tax_rate          NUMERIC(5,2)  NOT NULL DEFAULT 0
                                    CONSTRAINT fuel_purchases_tax_rate_check CHECK (tax_rate >= 0 AND tax_rate <= 100),
    taxable_amount    NUMERIC(14,2) NOT NULL CONSTRAINT fuel_purchases_taxable_check CHECK (taxable_amount > 0),
    tax_amount        NUMERIC(14,2) NOT NULL CONSTRAINT fuel_purchases_tax_check CHECK (tax_amount >= 0),
    total_amount      NUMERIC(14,2) NOT NULL CONSTRAINT fuel_purchases_total_check CHECK (total_amount > 0),
    payment_status    VARCHAR(20)   NOT NULL DEFAULT 'UNPAID'
                                    CONSTRAINT fuel_purchases_payment_status_check CHECK (payment_status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID')),
    paid_amount       NUMERIC(14,2) NOT NULL DEFAULT 0
                                    CONSTRAINT fuel_purchases_paid_amount_check CHECK (paid_amount >= 0),
    payment_reference VARCHAR(100)  CONSTRAINT fuel_purchases_payment_ref_not_blank CHECK (payment_reference IS NULL OR length(btrim(payment_reference)) > 0),
    paid_at           TIMESTAMPTZ,
    notes             VARCHAR(500)  CONSTRAINT fuel_purchases_notes_not_blank CHECK (notes IS NULL OR length(btrim(notes)) > 0),
    received_at       TIMESTAMPTZ   NOT NULL,
    received_by       BIGINT        NOT NULL REFERENCES users (id),
    updated_by        BIGINT        REFERENCES users (id),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fuel_purchases_supplier_invoice_key UNIQUE (supplier_id, invoice_number),
    CONSTRAINT fuel_purchases_amount_sum_check CHECK (total_amount = taxable_amount + tax_amount),
    CONSTRAINT fuel_purchases_paid_within_total_check CHECK (paid_amount <= total_amount),
    CONSTRAINT fuel_purchases_payment_consistency_check CHECK (
        (payment_status = 'UNPAID'         AND paid_amount = 0) OR
        (payment_status = 'PARTIALLY_PAID' AND paid_amount > 0 AND paid_amount < total_amount) OR
        (payment_status = 'PAID'           AND paid_amount = total_amount))
);

CREATE INDEX fuel_purchases_date_idx ON fuel_purchases (invoice_date DESC);
CREATE INDEX fuel_purchases_po_idx ON fuel_purchases (purchase_order_id) WHERE purchase_order_id IS NOT NULL;
CREATE INDEX fuel_purchases_tank_idx ON fuel_purchases (tank_id, received_at DESC);

ALTER TABLE fuel_stock_transactions ADD COLUMN reference_type VARCHAR(30);
ALTER TABLE fuel_stock_transactions ADD COLUMN reference_id BIGINT;
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_reference_check CHECK (
        (reference_type IS NULL AND reference_id IS NULL) OR
        (reference_type IS NOT NULL AND reference_id IS NOT NULL));
CREATE INDEX fuel_stock_transactions_ref_idx ON fuel_stock_transactions (reference_type, reference_id)
    WHERE reference_id IS NOT NULL;

ALTER TABLE fuel_stock_transactions DROP CONSTRAINT fuel_stock_transactions_type_check;
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_type_check CHECK (movement_type IN ('OPENING', 'PURCHASE', 'ADJUSTMENT_GAIN', 'ADJUSTMENT_LOSS'));

ALTER TABLE fuel_stock_transactions DROP CONSTRAINT fuel_stock_transactions_sign_check;
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_sign_check CHECK (
        (movement_type = 'OPENING'         AND quantity_litres >= 0) OR
        (movement_type = 'PURCHASE'        AND quantity_litres > 0)  OR
        (movement_type = 'ADJUSTMENT_GAIN' AND quantity_litres > 0)  OR
        (movement_type = 'ADJUSTMENT_LOSS' AND quantity_litres < 0));

INSERT INTO permissions (code, description) VALUES
    ('PURCHASE_RECEIVE',        'Receive fuel deliveries into storage tanks and record purchase invoices'),
    ('PURCHASE_PAYMENT_MANAGE', 'Update supplier payment status on fuel purchases');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'PURCHASE_RECEIVE'),
            ('SUPER_ADMIN', 'PURCHASE_PAYMENT_MANAGE'),
            ('ADMIN',       'PURCHASE_RECEIVE'),
            ('ADMIN',       'PURCHASE_PAYMENT_MANAGE'),
            ('MANAGER',     'PURCHASE_RECEIVE')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
