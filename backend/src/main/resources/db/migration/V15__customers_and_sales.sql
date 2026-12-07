-- =====================================================================
-- V15 - Customers, sales, sale items, payments and ledger widening (Phase 13A-13C).
--
-- Records POS fuel sales per nozzle with transaction-time unit prices,
-- split payments (CASH/UPI/CARD), idempotency keys, and one-way
-- cancellation reversals. Widens fuel_stock_transactions with SALE (<0)
-- and SALE_REVERSAL (>0).
-- =====================================================================

CREATE TABLE customers (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        BIGINT       REFERENCES users (id),
    name           VARCHAR(100) NOT NULL CONSTRAINT customers_name_not_blank CHECK (length(btrim(name)) > 0),
    phone          VARCHAR(15)  NOT NULL CONSTRAINT customers_phone_check CHECK (phone ~ '^[6-9][0-9]{9}$'),
    email          VARCHAR(254) CONSTRAINT customers_email_lower CHECK (email IS NULL OR email = lower(email)),
    vehicle_number VARCHAR(20)  CONSTRAINT customers_vehicle_upper CHECK (
                                    vehicle_number IS NULL
                                    OR (vehicle_number = upper(vehicle_number) AND length(btrim(vehicle_number)) > 0)),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT customers_phone_key UNIQUE (phone)
);

CREATE UNIQUE INDEX customers_user_key ON customers (user_id) WHERE user_id IS NOT NULL;

CREATE SEQUENCE sale_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE sales (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sale_number           VARCHAR(30)   NOT NULL CONSTRAINT sales_number_upper CHECK (sale_number = upper(sale_number)),
    idempotency_key       VARCHAR(100)  CONSTRAINT sales_idempotency_not_blank CHECK (
                                            idempotency_key IS NULL OR length(btrim(idempotency_key)) > 0),
    request_hash          VARCHAR(64),
    sale_time             TIMESTAMPTZ   NOT NULL,
    business_date         DATE          NOT NULL,
    customer_id           BIGINT        REFERENCES customers (id),
    -- FK to employees(id) is added in V16 once the employees table exists.
    attendant_employee_id BIGINT,
    shift_id              BIGINT        NOT NULL REFERENCES shifts (id),
    total_amount          NUMERIC(14,2) NOT NULL CONSTRAINT sales_total_check CHECK (total_amount > 0),
    status                VARCHAR(20)   NOT NULL DEFAULT 'COMPLETED'
                                        CONSTRAINT sales_status_check CHECK (status IN ('COMPLETED', 'CANCELLED')),
    cancelled_at          TIMESTAMPTZ,
    cancelled_by          BIGINT        REFERENCES users (id),
    cancellation_reason   VARCHAR(500)  CONSTRAINT sales_cancel_reason_check CHECK (
                                            cancellation_reason IS NULL OR length(btrim(cancellation_reason)) >= 3),
    created_by            BIGINT        NOT NULL REFERENCES users (id),
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT sales_sale_number_key UNIQUE (sale_number),
    CONSTRAINT sales_idempotency_pair_check CHECK (
        (idempotency_key IS NULL AND request_hash IS NULL) OR
        (idempotency_key IS NOT NULL AND request_hash IS NOT NULL)),
    CONSTRAINT sales_cancel_together CHECK (
        (status = 'COMPLETED' AND cancelled_at IS NULL AND cancelled_by IS NULL AND cancellation_reason IS NULL) OR
        (status = 'CANCELLED' AND cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL AND cancellation_reason IS NOT NULL))
);

CREATE UNIQUE INDEX sales_idempotency_key ON sales (idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX sales_time_idx ON sales (sale_time DESC);
CREATE INDEX sales_status_time_idx ON sales (status, sale_time DESC);
CREATE INDEX sales_business_date_shift_idx ON sales (business_date DESC, shift_id, status);
CREATE INDEX sales_created_by_idx ON sales (created_by, sale_time DESC);
CREATE INDEX sales_customer_idx ON sales (customer_id) WHERE customer_id IS NOT NULL;

CREATE TABLE sale_items (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sale_id          BIGINT        NOT NULL REFERENCES sales (id) ON DELETE CASCADE,
    line_number      INTEGER       NOT NULL CONSTRAINT sale_items_line_check CHECK (line_number >= 1),
    nozzle_id        BIGINT        NOT NULL REFERENCES fuel_nozzles (id),
    tank_id          BIGINT        NOT NULL REFERENCES fuel_tanks (id),
    fuel_category_id BIGINT        NOT NULL REFERENCES fuel_categories (id),
    quantity_litres  NUMERIC(12,3) NOT NULL CONSTRAINT sale_items_qty_check CHECK (quantity_litres > 0),
    unit_price       NUMERIC(10,2) NOT NULL CONSTRAINT sale_items_price_check CHECK (unit_price > 0),
    line_amount      NUMERIC(14,2) NOT NULL CONSTRAINT sale_items_amount_check CHECK (line_amount > 0),
    CONSTRAINT sale_items_line_key UNIQUE (sale_id, line_number),
    CONSTRAINT sale_items_nozzle_key UNIQUE (sale_id, nozzle_id)
);

CREATE INDEX sale_items_sale_idx ON sale_items (sale_id);
CREATE INDEX sale_items_fuel_idx ON sale_items (fuel_category_id);
CREATE INDEX sale_items_nozzle_idx ON sale_items (nozzle_id);

CREATE TABLE payments (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sale_id          BIGINT        NOT NULL REFERENCES sales (id) ON DELETE CASCADE,
    line_number      INTEGER       NOT NULL CONSTRAINT payments_line_check CHECK (line_number >= 1),
    method           VARCHAR(20)   NOT NULL CONSTRAINT payments_method_check CHECK (method IN ('CASH', 'UPI', 'CARD')),
    amount           NUMERIC(14,2) NOT NULL CONSTRAINT payments_amount_check CHECK (amount > 0),
    reference_number VARCHAR(100)  CONSTRAINT payments_ref_not_blank CHECK (reference_number IS NULL OR length(btrim(reference_number)) > 0),
    paid_at          TIMESTAMPTZ   NOT NULL,
    CONSTRAINT payments_line_key UNIQUE (sale_id, line_number)
);

CREATE INDEX payments_sale_idx ON payments (sale_id);

ALTER TABLE fuel_stock_transactions DROP CONSTRAINT fuel_stock_transactions_type_check;
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_type_check CHECK (movement_type IN ('OPENING', 'PURCHASE', 'SALE', 'SALE_REVERSAL', 'ADJUSTMENT_GAIN', 'ADJUSTMENT_LOSS'));

ALTER TABLE fuel_stock_transactions DROP CONSTRAINT fuel_stock_transactions_sign_check;
ALTER TABLE fuel_stock_transactions ADD
    CONSTRAINT fuel_stock_transactions_sign_check CHECK (
        (movement_type = 'OPENING'         AND quantity_litres >= 0) OR
        (movement_type = 'PURCHASE'        AND quantity_litres > 0)  OR
        (movement_type = 'SALE'            AND quantity_litres < 0)  OR
        (movement_type = 'SALE_REVERSAL'   AND quantity_litres > 0)  OR
        (movement_type = 'ADJUSTMENT_GAIN' AND quantity_litres > 0)  OR
        (movement_type = 'ADJUSTMENT_LOSS' AND quantity_litres < 0));

INSERT INTO permissions (code, description) VALUES
    ('SALE_RECORD',   'Record fuel sales and split payments'),
    ('SALE_READ',     'View own fuel sales and printable receipts'),
    ('SALE_READ_ALL', 'View all fuel sales, customer histories and daily summaries'),
    ('SALE_CANCEL',   'Cancel completed fuel sales and reverse tank stock');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'SALE_RECORD'),
            ('SUPER_ADMIN', 'SALE_READ'),
            ('SUPER_ADMIN', 'SALE_READ_ALL'),
            ('SUPER_ADMIN', 'SALE_CANCEL'),
            ('ADMIN',       'SALE_RECORD'),
            ('ADMIN',       'SALE_READ'),
            ('ADMIN',       'SALE_READ_ALL'),
            ('ADMIN',       'SALE_CANCEL'),
            ('MANAGER',     'SALE_RECORD'),
            ('MANAGER',     'SALE_READ'),
            ('MANAGER',     'SALE_READ_ALL'),
            ('MANAGER',     'SALE_CANCEL'),
            ('EMPLOYEE',    'SALE_RECORD'),
            ('EMPLOYEE',    'SALE_READ')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
