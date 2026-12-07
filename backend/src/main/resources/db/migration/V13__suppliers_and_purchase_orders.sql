-- =====================================================================
-- V13 - Suppliers and purchase orders (Phase 12A).
--
-- Master table of fuel suppliers (soft-deleted so historical orders keep
-- their foreign key and codes/GSTINs can be reused), plus purchase
-- orders and their line items (one-to-many). Fuel purchases (deliveries
-- into tanks) follow in V14 (Phase 12B).
-- =====================================================================

CREATE TABLE suppliers (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code           VARCHAR(20)  NOT NULL CONSTRAINT suppliers_code_upper CHECK (code = upper(code)),
    name           VARCHAR(120) NOT NULL CONSTRAINT suppliers_name_not_blank CHECK (length(btrim(name)) > 0),
    gstin          VARCHAR(15)  CONSTRAINT suppliers_gstin_upper CHECK (gstin IS NULL OR gstin = upper(gstin)),
    contact_person VARCHAR(100) CONSTRAINT suppliers_contact_not_blank CHECK (contact_person IS NULL OR length(btrim(contact_person)) > 0),
    phone          VARCHAR(20),
    email          VARCHAR(254) CONSTRAINT suppliers_email_lower CHECK (email IS NULL OR email = lower(email)),
    address        VARCHAR(500) CONSTRAINT suppliers_address_not_blank CHECK (address IS NULL OR length(btrim(address)) > 0),
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                                CONSTRAINT suppliers_status_check CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at     TIMESTAMPTZ
);

CREATE UNIQUE INDEX suppliers_code_key ON suppliers (code) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX suppliers_gstin_key ON suppliers (gstin) WHERE deleted_at IS NULL AND gstin IS NOT NULL;

CREATE SEQUENCE purchase_order_number_seq START 1;

CREATE TABLE purchase_orders (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    po_number              VARCHAR(30)   NOT NULL CONSTRAINT purchase_orders_number_upper CHECK (po_number = upper(po_number)),
    supplier_id            BIGINT        NOT NULL REFERENCES suppliers (id),
    order_date             DATE          NOT NULL,
    expected_delivery_date DATE,
    status                 VARCHAR(25)   NOT NULL DEFAULT 'DRAFT'
                                         CONSTRAINT purchase_orders_status_check CHECK (status IN ('DRAFT', 'SUBMITTED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED')),
    taxable_amount         NUMERIC(14,2) NOT NULL CONSTRAINT purchase_orders_taxable_check CHECK (taxable_amount > 0),
    tax_amount             NUMERIC(14,2) NOT NULL CONSTRAINT purchase_orders_tax_check CHECK (tax_amount >= 0),
    total_amount           NUMERIC(14,2) NOT NULL CONSTRAINT purchase_orders_total_check CHECK (total_amount > 0),
    notes                  VARCHAR(500)  CONSTRAINT purchase_orders_notes_not_blank CHECK (notes IS NULL OR length(btrim(notes)) > 0),
    created_by             BIGINT        NOT NULL REFERENCES users (id),
    submitted_at           TIMESTAMPTZ,
    cancelled_at           TIMESTAMPTZ,
    cancellation_reason    VARCHAR(500)  CONSTRAINT purchase_orders_cancel_reason_not_blank CHECK (cancellation_reason IS NULL OR length(btrim(cancellation_reason)) > 0),
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT purchase_orders_po_number_key UNIQUE (po_number),
    CONSTRAINT purchase_orders_delivery_date_check CHECK (expected_delivery_date IS NULL OR expected_delivery_date >= order_date),
    CONSTRAINT purchase_orders_amount_sum_check CHECK (total_amount = taxable_amount + tax_amount)
);

CREATE INDEX purchase_orders_supplier_idx ON purchase_orders (supplier_id, order_date DESC);
CREATE INDEX purchase_orders_date_idx ON purchase_orders (order_date DESC);

CREATE TABLE purchase_order_items (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    purchase_order_id BIGINT        NOT NULL REFERENCES purchase_orders (id) ON DELETE CASCADE,
    line_number       SMALLINT      NOT NULL CONSTRAINT purchase_order_items_line_check CHECK (line_number >= 1),
    fuel_category_id  BIGINT        NOT NULL REFERENCES fuel_categories (id),
    quantity_litres   NUMERIC(12,3) NOT NULL CONSTRAINT purchase_order_items_qty_check CHECK (quantity_litres > 0),
    unit_price        NUMERIC(10,2) NOT NULL CONSTRAINT purchase_order_items_price_check CHECK (unit_price > 0),
    tax_rate          NUMERIC(5,2)  NOT NULL DEFAULT 0
                                    CONSTRAINT purchase_order_items_tax_rate_check CHECK (tax_rate >= 0 AND tax_rate <= 100),
    taxable_amount    NUMERIC(14,2) NOT NULL CONSTRAINT purchase_order_items_taxable_check CHECK (taxable_amount > 0),
    tax_amount        NUMERIC(14,2) NOT NULL CONSTRAINT purchase_order_items_tax_check CHECK (tax_amount >= 0),
    line_total        NUMERIC(14,2) NOT NULL CONSTRAINT purchase_order_items_total_check CHECK (line_total > 0),
    CONSTRAINT purchase_order_items_fuel_key UNIQUE (purchase_order_id, fuel_category_id),
    CONSTRAINT purchase_order_items_line_key UNIQUE (purchase_order_id, line_number),
    CONSTRAINT purchase_order_items_amount_sum_check CHECK (line_total = taxable_amount + tax_amount)
);

INSERT INTO permissions (code, description) VALUES
    ('SUPPLIER_READ',         'View fuel suppliers'),
    ('SUPPLIER_MANAGE',       'Register, update, change status and delete fuel suppliers'),
    ('PURCHASE_READ',         'View purchase orders and fuel deliveries'),
    ('PURCHASE_ORDER_MANAGE', 'Create, edit, submit and cancel purchase orders');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'SUPPLIER_READ'),
            ('SUPER_ADMIN', 'SUPPLIER_MANAGE'),
            ('SUPER_ADMIN', 'PURCHASE_READ'),
            ('SUPER_ADMIN', 'PURCHASE_ORDER_MANAGE'),
            ('ADMIN',       'SUPPLIER_READ'),
            ('ADMIN',       'SUPPLIER_MANAGE'),
            ('ADMIN',       'PURCHASE_READ'),
            ('ADMIN',       'PURCHASE_ORDER_MANAGE'),
            ('MANAGER',     'SUPPLIER_READ'),
            ('MANAGER',     'SUPPLIER_MANAGE'),
            ('MANAGER',     'PURCHASE_READ'),
            ('MANAGER',     'PURCHASE_ORDER_MANAGE')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
