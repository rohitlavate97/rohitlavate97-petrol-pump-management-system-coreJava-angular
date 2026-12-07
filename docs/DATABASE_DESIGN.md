# Database Design

PostgreSQL 16. The schema below is the target design; each module's tables are created
by a Flyway migration in the phase that implements the module (see the migration plan).
Details such as column lengths may be refined in those migrations, and this document is
updated alongside them.

The master prompt suggests 30 tables. Seven more are added where a requirement needs
its own entity: `dispensers`, `tank_calibrations`, `nozzle_meter_readings`,
`nozzle_maintenance_logs`, `leave_balances`, `complaint_categories` and
`password_reset_tokens` — **37 tables** in total.

## 1. ER diagrams

Split by domain for readability. Columns shown are the keys and the most important
fields; the full column list is in the table catalogue.

### 1.1 Identity and access

```mermaid
erDiagram
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : "assigned via"
    roles ||--o{ role_permissions : grants
    permissions ||--o{ role_permissions : "granted via"
    users ||--o{ refresh_tokens : owns
    users ||--o{ password_reset_tokens : requests
    users ||--o{ notifications : receives
    users ||--o{ audit_logs : performs
    users |o--o| employees : "linked to"
    users |o--o| customers : "linked to"

    users {
        bigint id PK
        varchar username UK
        varchar email UK
        varchar password_hash
        varchar status
        timestamptz deleted_at
    }
    roles {
        bigint id PK
        varchar code UK
        varchar name
    }
    permissions {
        bigint id PK
        varchar code UK
    }
    user_roles {
        bigint user_id PK, FK
        bigint role_id PK, FK
    }
    role_permissions {
        bigint role_id PK, FK
        bigint permission_id PK, FK
    }
    refresh_tokens {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        timestamptz expires_at
        timestamptz revoked_at
    }
    password_reset_tokens {
        bigint id PK
        bigint user_id FK
        char token_hash UK
        timestamptz expires_at
        timestamptz used_at
    }
    notifications {
        bigint id PK
        bigint user_id FK
        varchar type
        timestamptz read_at
    }
    audit_logs {
        bigint id PK
        bigint actor_user_id FK
        varchar action
        varchar entity_type
        bigint entity_id
        jsonb changes
    }
    employees {
        bigint id PK
        bigint user_id FK, UK
        varchar employee_code UK
    }
    customers {
        bigint id PK
        bigint user_id FK, UK
        varchar phone UK
    }
```

### 1.2 Fuel, tanks, dispensers and nozzles

```mermaid
erDiagram
    fuel_categories ||--o{ fuel_price_history : "price changes"
    fuel_categories ||--o{ fuel_tanks : stores
    fuel_tanks ||--o{ tank_calibrations : "calibrated by"
    fuel_tanks ||--o{ fuel_stock_transactions : "stock ledger"
    fuel_tanks ||--o{ fuel_nozzles : feeds
    dispensers ||--o{ fuel_nozzles : has
    fuel_nozzles ||--o{ nozzle_meter_readings : records
    fuel_nozzles ||--o{ nozzle_maintenance_logs : maintains
    shifts ||--o{ nozzle_meter_readings : during

    fuel_categories {
        bigint id PK
        varchar code UK
        varchar name UK
        numeric price_per_litre
        boolean active
        timestamptz deleted_at
    }
    fuel_price_history {
        bigint id PK
        bigint fuel_category_id FK
        numeric old_price
        numeric new_price
        timestamptz effective_from
        bigint changed_by FK
    }
    fuel_tanks {
        bigint id PK
        varchar tank_number UK
        bigint fuel_category_id FK
        numeric capacity_litres
        numeric current_stock_litres
        numeric min_threshold_litres
    }
    tank_calibrations {
        bigint id PK
        bigint tank_id FK
        numeric dip_mm
        numeric volume_litres
    }
    fuel_stock_transactions {
        bigint id PK
        bigint tank_id FK
        varchar txn_type
        numeric quantity_change
        numeric balance_after
        varchar reference_type
        bigint reference_id
    }
    dispensers {
        bigint id PK
        varchar code UK
        varchar serial_number UK
        varchar status
    }
    fuel_nozzles {
        bigint id PK
        bigint dispenser_id FK
        int nozzle_number
        bigint tank_id FK
        numeric current_meter_reading
        varchar status
    }
    nozzle_meter_readings {
        bigint id PK
        bigint nozzle_id FK
        bigint shift_id FK
        date reading_date
        numeric opening_reading
        numeric closing_reading
        numeric discrepancy_litres
    }
    nozzle_maintenance_logs {
        bigint id PK
        bigint nozzle_id FK
        varchar maintenance_type
        varchar status
        timestamptz started_at
        timestamptz completed_at
        timestamptz cancelled_at
        numeric cost
    }
    shifts {
        bigint id PK
        varchar name UK
    }
```

### 1.3 Purchasing and sales

```mermaid
erDiagram
    suppliers ||--o{ purchase_orders : receives
    purchase_orders ||--|{ purchase_order_items : contains
    fuel_categories ||--o{ purchase_order_items : ordered
    suppliers ||--o{ fuel_purchases : invoices
    purchase_orders |o--o{ fuel_purchases : fulfilled_by
    fuel_tanks ||--o{ fuel_purchases : "received into"
    sales ||--|{ sale_items : contains
    sales ||--|{ payments : "paid by"
    fuel_nozzles ||--o{ sale_items : dispenses
    fuel_categories ||--o{ sale_items : sold
    customers |o--o{ sales : buys
    employees ||--o{ sales : attends

    suppliers {
        bigint id PK
        varchar code UK
        varchar gstin UK
        varchar name
    }
    purchase_orders {
        bigint id PK
        varchar po_number UK
        bigint supplier_id FK
        varchar status
        numeric total_amount
    }
    purchase_order_items {
        bigint id PK
        bigint purchase_order_id FK
        bigint fuel_category_id FK
        numeric quantity_litres
        numeric unit_price
        numeric tax_rate
    }
    fuel_purchases {
        bigint id PK
        bigint supplier_id FK
        bigint purchase_order_id FK
        bigint tank_id FK
        varchar invoice_number
        numeric quantity_litres
        numeric total_amount
        varchar payment_status
    }
    sales {
        bigint id PK
        varchar sale_number UK
        varchar idempotency_key UK
        bigint customer_id FK
        bigint attendant_employee_id FK
        numeric total_amount
        varchar status
    }
    sale_items {
        bigint id PK
        bigint sale_id FK
        bigint nozzle_id FK
        bigint fuel_category_id FK
        numeric quantity_litres
        numeric unit_price
        numeric line_amount
    }
    payments {
        bigint id PK
        bigint sale_id FK
        varchar method
        numeric amount
        varchar reference_number
    }
    fuel_tanks {
        bigint id PK
    }
    fuel_nozzles {
        bigint id PK
    }
    fuel_categories {
        bigint id PK
    }
    customers {
        bigint id PK
    }
    employees {
        bigint id PK
    }
```

### 1.4 Workforce

```mermaid
erDiagram
    employees ||--o{ attendance : records
    shifts ||--o{ attendance : scheduled
    employees ||--o{ leave_balances : holds
    leave_types ||--o{ leave_balances : "quota of"
    employees ||--o{ leave_requests : applies
    leave_types ||--o{ leave_requests : "type of"
    users |o--o{ leave_requests : reviews

    employees {
        bigint id PK
        varchar employee_code UK
        varchar designation
        date date_of_joining
        numeric monthly_salary
        varchar employment_status
    }
    shifts {
        bigint id PK
        varchar name UK
        time start_time
        time end_time
        int grace_minutes
    }
    attendance {
        bigint id PK
        bigint employee_id FK
        bigint shift_id FK
        date attendance_date
        timestamptz check_in_at
        timestamptz check_out_at
        varchar status
    }
    leave_types {
        bigint id PK
        varchar code UK
        numeric annual_quota_days
    }
    leave_balances {
        bigint id PK
        bigint employee_id FK
        bigint leave_type_id FK
        int year
        numeric allocated_days
        numeric used_days
    }
    leave_requests {
        bigint id PK
        bigint employee_id FK
        bigint leave_type_id FK
        date start_date
        date end_date
        varchar status
        bigint reviewed_by FK
    }
    users {
        bigint id PK
    }
```

### 1.5 Customer service and finance

```mermaid
erDiagram
    customers |o--o{ feedback : gives
    sales |o--o{ feedback : about
    customers |o--o{ complaints : raises
    complaint_categories ||--o{ complaints : classifies
    employees |o--o{ complaints : "assigned to"
    expense_categories ||--o{ expenses : groups
    employees |o--o{ expenses : "salary of"
    users ||--o{ expenses : submits

    feedback {
        bigint id PK
        bigint customer_id FK
        bigint sale_id FK
        smallint rating
    }
    complaint_categories {
        bigint id PK
        varchar code UK
    }
    complaints {
        bigint id PK
        varchar complaint_number UK
        bigint category_id FK
        bigint customer_id FK
        bigint assigned_to FK
        varchar status
        varchar priority
    }
    expense_categories {
        bigint id PK
        varchar code UK
    }
    expenses {
        bigint id PK
        bigint category_id FK
        date expense_date
        numeric amount
        varchar status
        bigint submitted_by FK
        bigint approved_by FK
    }
    customers {
        bigint id PK
    }
    sales {
        bigint id PK
    }
    employees {
        bigint id PK
    }
    users {
        bigint id PK
    }
```

## 2. Table catalogue

All tables also have `created_at` and `updated_at` (`TIMESTAMPTZ NOT NULL DEFAULT now()`)
unless noted as append-only. "Soft delete" means a nullable `deleted_at` column.

### Identity and access

| Table | Purpose | Key columns and constraints |
|-------|---------|----------------------------|
| `users` ✔ | Login accounts (V2; `locked_until` V3) | `username`, `email` stored lower-case (CHECK) with partial unique indexes `users_username_key` / `users_email_key` (`WHERE deleted_at IS NULL`), `password_hash` (bcrypt-sha256, 60 chars), `full_name`, `phone` (CHECK `^[6-9][0-9]{9}$`), `status` ∈ {ACTIVE, LOCKED, DISABLED}, `failed_login_attempts`, `last_login_at`; soft delete |
| `roles` | SUPER_ADMIN, ADMIN, MANAGER, EMPLOYEE, CUSTOMER | `code` UK, `name`, `description` |
| `permissions` | Fine-grained rights, e.g. `FUEL_CATEGORY_WRITE`, `SALE_CANCEL` | `code` UK, `description` |
| `user_roles` | Many-to-many users ↔ roles | PK (`user_id`, `role_id`) |
| `role_permissions` | Many-to-many roles ↔ permissions | PK (`role_id`, `permission_id`) |
| `refresh_tokens` | Long-lived session tokens | `token_hash` UK (SHA-256 hex), `user_id`, `family_id`, `expires_at`, `revoked_at`, `replaced_by_id`, `user_agent`, `ip_address`; append-only |
| `password_reset_tokens` | One-time reset links | `token_hash` UK, `user_id`, `expires_at`, `used_at`; append-only |
| `notifications` | In-app notifications (leave decisions, low stock) | `user_id`, `type`, `title`, `message`, `read_at` |
| `audit_logs` | Who changed what | `actor_user_id` (nullable for system), `action`, `entity_type`, `entity_id`, `changes` JSONB (old/new), `request_id`, `ip_address`; append-only |

### People

| Table | Purpose | Key columns and constraints |
|-------|---------|----------------------------|
| `employees` | Staff records (an employee may have no login) | `employee_code` UK, `user_id` UK nullable, `first_name`, `last_name`, `phone`, `email`, `designation`, `date_of_joining`, `monthly_salary` NUMERIC(12,2) ≥ 0, `employment_status` ∈ {ACTIVE, ON_LEAVE, RESIGNED, TERMINATED}, `address`, `emergency_contact`; soft delete |
| `customers` ✔ | Registered or walk-in customers | `phone` UK (Indian 10-digit regex), `user_id` partial UK nullable, `name` not blank, `email` lower-case, `vehicle_number` upper-case |

### Fuel and equipment

| Table | Purpose | Key columns and constraints |
|-------|---------|----------------------------|
| `fuel_categories` ✔ | Configurable fuel types | `code` upper-case, unique among live rows; `name` unique ignoring case (`lower(name)` index) among live rows; `description`, `price_per_litre` NUMERIC(10,2) > 0, `active`; soft delete |
| `fuel_price_history` ✔ | Every price change | `fuel_category_id`, `old_price` (NULL for the initial price), `new_price`, `effective_from`, `changed_by`, `reason`; append-only; old ≠ new |
| `fuel_tanks` ✔ | Underground storage tanks | `tank_number` upper-case, unique among live rows; `fuel_category_id`; `capacity_litres` NUMERIC(12,3) > 0; `current_stock_litres` CHECK (≥ 0 AND ≤ capacity); `min_threshold_litres` CHECK (≥ 0 AND < capacity); `status` ∈ {ACTIVE, MAINTENANCE, INACTIVE}; soft delete. No `opening_stock_litres` column: the OPENING ledger row holds it (10A decision) |
| `tank_calibrations` ✔ | Dip-to-volume chart for each tank | `tank_id`, `dip_mm` NUMERIC(7,1) ≥ 0, `volume_litres` NUMERIC(12,3) ≥ 0, UK (`tank_id`, `dip_mm`); chart-level rules (strictly increasing, within capacity) enforced by the application on the whole chart |
| `fuel_stock_transactions` ✔ | Append-only stock ledger | `tank_id`, `movement_type` ∈ {OPENING, PURCHASE, SALE, SALE_REVERSAL, ADJUSTMENT_GAIN, ADJUSTMENT_LOSS} (widened in V8/V14/V15), `quantity_litres` signed, its sign fixed per type by `fuel_stock_transactions_sign_check` (OPENING ≥ 0, PURCHASE > 0, SALE < 0, SALE_REVERSAL > 0, GAIN > 0, LOSS < 0), `balance_after_litres` ≥ 0, `reason` (≥ 3 characters after trimming for adjustments), `reference_type`, `reference_id` (paired CHECK `fuel_stock_transactions_reference_check`, partial index `fuel_stock_transactions_ref_idx`, added in V14), `created_by`, `created_at` (microseconds); index (`tank_id`, `created_at` DESC) serves the date-range listing. Column names differ from the first draft (`txn_type`, `quantity_change`) for unit clarity |
| `dispensers` ✔ | Physical dispensing machines | `code` upper-case, unique among live rows; `name` not blank; `make`; `serial_number` upper-case, unique among live rows when present; `installed_on` DATE; `status` ∈ {ACTIVE, MAINTENANCE, INACTIVE}; soft delete |
| `fuel_nozzles` ✔ | Nozzles on a dispenser, each fed by one tank | `dispenser_id` FK, `nozzle_number` 1–99 unique per dispenser among live rows, `tank_id` FK (index among live rows; the fuel comes from the tank), `opening_meter_reading` ≥ 0 and `current_meter_reading` ≥ opening, NUMERIC(14,3); `status` ∈ {ACTIVE, MAINTENANCE, INACTIVE}; soft delete |
| `nozzle_meter_readings` ✔ | Opening/closing totalizer readings per shift | `nozzle_id`, `shift_id`, `reading_date` (business day the shift starts), `previous_reading` (the meter before), `opening_reading` ≥ previous, `closing_reading` ≥ opening (NULL while open), generated `opening_gap_litres` and `dispensed_litres`, `opened_by/at`, `closed_by/at` (set together); UK (`nozzle_id`, `reading_date`, `shift_id`); at most one open reading per nozzle (partial unique index); partial index of gaps. Discrepancy queries join completed `sale_items`/`sales` by `(nozzle_id, reading_date, shift_id)` in 13A |
| `nozzle_maintenance_logs` ✔ | Maintenance history | `nozzle_id`, `maintenance_type` ∈ {CALIBRATION, CLEANING, INSPECTION, PREVENTIVE, REPAIR, REPLACEMENT}, `description` not blank, `status` ∈ {IN_PROGRESS, COMPLETED, CANCELLED}, `started_at`, `completed_at`, `cancelled_at` (all times ≥ `started_at`), `cost` NUMERIC(12,2) ≥ 0, `performed_by`, `notes`, `started_by`, `completed_by`, `cancelled_by`; `nozzle_maintenance_logs_state_check` pairs status with completion/cancellation fields; partial unique index `nozzle_maintenance_logs_one_open` (`WHERE status = 'IN_PROGRESS'`); indexes on `(nozzle_id, started_at DESC)` and `(started_at DESC)` |

### Purchasing

| Table | Purpose | Key columns and constraints |
|-------|---------|----------------------------|
| `suppliers` ✔ | Fuel suppliers | `code` upper-case UK (live rows), `name` not blank, `gstin` upper-case UK (live rows when present), `contact_person`, `phone`, `email` lower-case, `address`, `status` ∈ {ACTIVE, INACTIVE}; soft delete |
| `purchase_orders` ✔ | Orders placed with suppliers | `po_number` upper-case UK (sequence `purchase_order_number_seq` when omitted), `supplier_id` FK, `order_date`, `expected_delivery_date` ≥ `order_date`, `status` ∈ {DRAFT, SUBMITTED, PARTIALLY_RECEIVED, RECEIVED, CANCELLED}, `taxable_amount` > 0, `tax_amount` ≥ 0, `total_amount = taxable_amount + tax_amount`, `notes`, `created_by`, `submitted_at`, `cancelled_at`, `cancellation_reason` |
| `purchase_order_items` ✔ | Lines of an order | `purchase_order_id` FK (`ON DELETE CASCADE`), `line_number` ≥ 1, `fuel_category_id` FK, `quantity_litres` NUMERIC(12,3) > 0, `unit_price` NUMERIC(10,2) > 0, `tax_rate` NUMERIC(5,2) 0–100, `taxable_amount` > 0, `tax_amount` ≥ 0, `line_total = taxable_amount + tax_amount`; UK (`purchase_order_id`, `fuel_category_id`) and UK (`purchase_order_id`, `line_number`) |
| `fuel_purchases` ✔ | Received deliveries with invoice | `supplier_id` FK, `purchase_order_id` nullable FK, `fuel_category_id` FK, `tank_id` FK, `invoice_number` upper-case VARCHAR(50), `invoice_date`, `quantity_litres` NUMERIC(12,3) > 0, `unit_price` NUMERIC(10,2) > 0, `tax_rate` NUMERIC(5,2) 0–100, `taxable_amount` > 0, `tax_amount` ≥ 0, `total_amount = taxable_amount + tax_amount`, `payment_status` ∈ {UNPAID, PARTIALLY_PAID, PAID}, `paid_amount` consistency CHECK (`fuel_purchases_payment_consistency_check`), `payment_reference`, `paid_at`, `notes`, `received_at`, `received_by`, `updated_by`; UK (`supplier_id`, `invoice_number`) |

### Sales

| Table | Purpose | Key columns and constraints |
|-------|---------|----------------------------|
| `sales` ✔ | Sale header | `sale_number` upper-case UK (`sale_number_seq`), `idempotency_key` partial UK paired with `request_hash`, `sale_time`, `business_date`, `customer_id` nullable FK, `attendant_employee_id` nullable (FK added in V16), `shift_id` FK, `total_amount` > 0, `status` ∈ {COMPLETED, CANCELLED}, `cancelled_at`, `cancelled_by`, `cancellation_reason` (`sales_cancel_together`), `created_by` |
| `sale_items` ✔ | Fuel dispensed per nozzle | `sale_id` FK (`ON DELETE CASCADE`), `line_number` ≥ 1, `nozzle_id` FK, `tank_id` FK, `fuel_category_id` FK, `quantity_litres` > 0, `unit_price` > 0 (snapshot at sale time), `line_amount` > 0; UK (`sale_id`, `line_number`) and UK (`sale_id`, `nozzle_id`) |
| `payments` ✔ | One or more payments per sale | `sale_id` FK (`ON DELETE CASCADE`), `line_number` ≥ 1, `method` ∈ {CASH, UPI, CARD}, `amount` > 0, `reference_number` (mandatory for UPI/CARD), `paid_at`; UK (`sale_id`, `line_number`) |

### Workforce

| Table | Purpose | Key columns and constraints |
|-------|---------|----------------------------|
| `shifts` ✔ | Shift definitions (seeded in V11: Morning 06–14, Evening 14–22, Night 22–06) | `name` UK, `start_time`, `end_time` (≠ start), generated `crosses_midnight`, `grace_minutes` 0–120; managed from 15A |
| `attendance` | Daily check-in/out | `employee_id`, `shift_id`, `attendance_date`, `check_in_at`, `check_out_at` CHECK (> check-in), `status` ∈ {PRESENT, LATE, HALF_DAY, ABSENT, ON_LEAVE}, `late_minutes`, `early_departure_minutes`, UK (`employee_id`, `attendance_date`) |
| `leave_types` | Configurable leave types | `code` UK, `name`, `annual_quota_days`, `paid`, `active` |
| `leave_balances` | Per employee, type and year | `employee_id`, `leave_type_id`, `year`, `allocated_days`, `used_days` CHECK (≤ allocated), UK (`employee_id`, `leave_type_id`, `year`) |
| `leave_requests` | Applications and decisions | `employee_id`, `leave_type_id`, `start_date`, `end_date` ≥ start, `days`, `reason`, `status` ∈ {PENDING, APPROVED, REJECTED, CANCELLED}, `reviewed_by`, `reviewed_at`, `review_comment`; no overlapping PENDING/APPROVED requests (exclusion constraint) |

### Customer service and finance

| Table | Purpose | Key columns and constraints |
|-------|---------|----------------------------|
| `feedback` | Ratings and comments | `customer_id` nullable, `sale_id` nullable, `rating` SMALLINT CHECK 1–5, `comments` |
| `complaint_categories` | Configurable categories | `code` UK, `name`, `active` |
| `complaints` | Complaint tracking | `complaint_number` UK, `category_id`, `customer_id` nullable, `subject`, `description`, `priority` ∈ {LOW, MEDIUM, HIGH}, `status` ∈ {OPEN, ASSIGNED, IN_PROGRESS, RESOLVED, CLOSED, REJECTED}, `assigned_to`, `admin_response`, `resolved_at` |
| `expense_categories` | SALARY, ELECTRICITY, MAINTENANCE, OPERATIONAL, ... | `code` UK, `name`, `active`; soft delete |
| `expenses` | Expense records with approval | `category_id`, `expense_date`, `amount` > 0, `description`, `vendor`, `payment_method`, `employee_id` nullable (salary payouts), `status` ∈ {PENDING, APPROVED, REJECTED}, `submitted_by`, `approved_by`, `approved_at` |

## 3. Conventions and data types

| Concern | Convention |
|---------|------------|
| Naming | `snake_case`, plural table names, FK columns named `<entity>_id` |
| Primary keys | `BIGINT GENERATED ALWAYS AS IDENTITY` (SQL-standard identity, not `SERIAL`) |
| Money | `NUMERIC(14,2)` for amounts, `NUMERIC(10,2)` for price per litre |
| Fuel quantity | `NUMERIC(12,3)` litres (millilitre precision) |
| Meter readings | `NUMERIC(14,3)` (cumulative totalizers grow large) |
| Tax rate | `NUMERIC(5,2)` percent |
| Instants | `TIMESTAMPTZ`, stored in UTC |
| Business dates | `DATE`, interpreted in the station's time zone (configurable, default `Asia/Kolkata`) |
| Status values | `VARCHAR(30)` + `CHECK (status IN (...))`, mirrored by a Java enum. Chosen over PostgreSQL `ENUM` types because adding a value is a simple migration |
| Audit columns | `created_at`, `updated_at` set by the application (`BaseEntity`, injected `Clock`), `created_at` also defaults to `now()`; `created_by` where the actor matters |
| Soft delete | `deleted_at TIMESTAMPTZ NULL` on master data only (categories, tanks, suppliers, employees, users). Transactions are never deleted — they are cancelled or reversed |

### Java ↔ PostgreSQL type mapping (JDBC)

| PostgreSQL | Java | JDBC accessor |
|------------|------|---------------|
| `BIGINT` | `long` / `Long` (nullable FK) | `getLong` + `wasNull()` |
| `NUMERIC(p,s)` | `BigDecimal` | `getBigDecimal` |
| `VARCHAR`, `TEXT` | `String` | `getString` |
| `BOOLEAN` | `boolean` | `getBoolean` |
| `DATE` | `LocalDate` | `getObject(col, LocalDate.class)` |
| `TIME` | `LocalTime` | `getObject(col, LocalTime.class)` |
| `TIMESTAMPTZ` | `OffsetDateTime` / `Instant` | `getObject(col, OffsetDateTime.class)` |
| `JSONB` | `String` → Jackson | `getString`, insert with `?::jsonb` |

**Never** `double`/`float` for money or litres: `0.1 + 0.2 != 0.3` in binary floating point.
`BigDecimal` values are created from strings or `BigDecimal.valueOf`, never
`new BigDecimal(0.1)`, and every division specifies a scale and `RoundingMode.HALF_UP`.

## 4. Normalization decisions

The schema is in **third normal form**: every non-key column depends on the key, the
whole key, and nothing but the key. Many-to-many relationships use junction tables
(`user_roles`, `role_permissions`), and lookup data that users can change
(fuel categories, leave types, complaint and expense categories) lives in tables, not
hard-coded enums.

Deliberate, documented exceptions — each one stores a *fact as of a moment* or a
*verified cache*:

| Column | Why it is stored | How it stays correct |
|--------|------------------|----------------------|
| `sale_items.unit_price` | Price at transaction time; `fuel_categories.price_per_litre` changes later | Historical snapshot by design, never recalculated |
| `sales.total_amount` | Avoids summing items for every list/report query | Computed in the service inside the same transaction; checked equal to Σ payments |
| `fuel_tanks.current_stock_litres` | Stock checks must be fast and lockable | Updated in the same transaction as each ledger row; `fuel_stock_transactions` is the source of truth; inventory report reconciles both |
| `fuel_nozzles.current_meter_reading` | Next reading's opening value | Updated with each closing reading in one transaction |
| `employees.monthly_salary` | Current salary for payroll expenses | Salary changes are recorded in `audit_logs` (employee history) |

## 5. Indexing strategy

PostgreSQL automatically indexes primary keys and unique constraints, but **not foreign
keys**. Rules:

1. Every FK column used in joins or `ON DELETE` checks gets an index.
2. Columns used in date-range reports get B-tree indexes, composite with the most
   selective equality column first.
3. Partial indexes for small "work queue" subsets.
4. Uniqueness on soft-deleted tables is enforced only for live rows.

| Index | Serves |
|-------|--------|
| `sales (sale_time)` | Daily/monthly reports, recent transactions |
| `sales (status, sale_time)` | Completed-sales reports excluding cancellations |
| `sale_items (sale_id)`, `payments (sale_id)` | Loading a sale with its children |
| `sale_items (fuel_category_id)` | Fuel-wise sales reports |
| `fuel_stock_transactions (tank_id, created_at)` | Stock movement history per tank |
| `fuel_price_history (fuel_category_id, effective_from DESC)` | Latest price changes |
| `attendance (attendance_date)` | Daily attendance board (per-employee lookups use the unique key) |
| `leave_requests (employee_id, start_date)` | Employee leave history and overlap checks |
| `leave_requests (status) WHERE status = 'PENDING'` | Pending approvals queue (partial) |
| `complaints (status) WHERE status IN ('OPEN','ASSIGNED','IN_PROGRESS')` | Open complaints (partial) |
| `expenses (expense_date)`, `expenses (category_id)` | Monthly expense reports |
| `fuel_purchases (invoice_date)` | Purchase reports |
| `audit_logs (entity_type, entity_id)`, `audit_logs (created_at)` | Entity history, audit search |
| `refresh_tokens (user_id)` | Revoking all sessions of a user |
| `UNIQUE (code) WHERE deleted_at IS NULL` on soft-deleted master tables | A deleted category's code can be reused |

Indexes are verified with `EXPLAIN ANALYZE` against seeded data in Phase 26; unused
indexes are removed because every index slows down writes.

## 6. Transaction-safe inventory updates

Requirement: sales reduce stock, stock never goes negative, and concurrent sales must
not corrupt inventory. Strategy: **pessimistic row locking inside one transaction**,
with database constraints as the last line of defense.

```sql
BEGIN;  -- READ COMMITTED (PostgreSQL default)

-- 1. Lock the tank row. A second sale on the same tank waits here until we commit.
SELECT current_stock_litres
  FROM fuel_tanks
 WHERE id = ? AND deleted_at IS NULL
   FOR UPDATE;

-- 2. In Java: if current_stock < requested quantity -> throw InsufficientStockException
--    (the transaction manager rolls back and releases the lock).

-- 3. Write the sale, items and payments.
INSERT INTO sales (...) VALUES (...);
INSERT INTO sale_items (...) VALUES (...);
INSERT INTO payments (...) VALUES (...);

-- 4. Reduce stock and append to the ledger.
UPDATE fuel_tanks SET current_stock_litres = current_stock_litres - ?, updated_at = now()
 WHERE id = ?;
INSERT INTO fuel_stock_transactions (tank_id, txn_type, quantity_change, balance_after, ...)
VALUES (?, 'SALE', -?, ?, ...);

COMMIT;
```

Why this design:

- **`FOR UPDATE` serializes writers per tank only.** Sales on different tanks proceed in
  parallel; two sales on the same tank cannot both read the old stock (no lost update).
- **`READ COMMITTED` is enough** because the locked row is re-read after the lock is
  granted. `SERIALIZABLE` would also work but adds retry handling for serialization
  failures with no benefit here.
- **Deadlock avoidance:** a sale touching several tanks locks them in ascending `id`
  order, so two transactions can never wait on each other in a cycle.
- **`CHECK (current_stock_litres >= 0)`** guarantees correctness even if application code
  has a bug.
- **Idempotency:** `sales.idempotency_key` is UNIQUE. A client retry with the same
  `Idempotency-Key` header hits the constraint and the API returns the original sale
  instead of dispensing twice.
- **Alternative considered — optimistic locking** (`version` column, `UPDATE ... WHERE
  version = ?`, retry on 0 rows): good for low contention; rejected for tanks because a
  busy pump hits the same tank constantly and retries would be frequent.

Phase 6C already verifies the locking mechanism against PostgreSQL
(`TransactionIntegrationTest.selectForUpdate`: ten concurrent decrements of one row, no lost
update). Phase 13C proves the full sale flow with a concurrency test: N threads sell from one tank
simultaneously via `CountDownLatch`; the final stock must equal opening stock minus the
sum of successful sales, and never be negative.

## 7. Migration plan

Flyway migrations live in `backend/src/main/resources/db/migration`. Each phase adds new
versioned files; **applied migrations are never edited** — corrections are new versions.

| Migration | Phase | Content |
|-----------|-------|---------|
| `V1__baseline.sql` ✔ | 6A | `btree_gist` extension (for leave overlap constraints). The originally planned `updated_at` trigger was dropped: timestamps are set in Java from the injected `Clock`, one source of truth |
| `V2__identity_and_access.sql` ✔ | 7A | users, roles, permissions, junctions, refresh and reset tokens, audit_logs; seeds the five roles (registration needs `CUSTOMER`) |
| `V3__login_lockout.sql` ✔ | 7C | `users.locked_until` for the temporary login lock-out (added when Phase 7C was designed; later migrations renumbered) |
| `V4__seed_permissions.sql` ✔ | 8A | Identity/admin permissions and their role mapping, mirroring `RolePermissions` (sync-tested); modules add their own permissions in their migrations |
| `V5__fuel_categories.sql` ✔ | 9 | fuel_categories, fuel_price_history, fuel permissions |
| `V6__fuel_tanks.sql` ✔ | 10A | fuel_tanks, fuel_stock_transactions (OPENING movements), tank permissions |
| `V7__tank_calibrations.sql` ✔ | 10B | tank_calibrations (dip-to-volume charts) and the calibration permission |
| `V8__stock_adjustments.sql` ✔ | 10C | Ledger movement types widened with ADJUSTMENT_GAIN / ADJUSTMENT_LOSS, per-type sign check, mandatory adjustment reason, `STOCK_ADJUST` |
| `V9__dispensers.sql` ✔ | 11A | dispensers and the dispenser permissions |
| `V10__fuel_nozzles.sql` ✔ | 11B | fuel_nozzles (nozzle → dispenser and tank) |
| `V11__meter_readings.sql` ✔ | 11C | shifts (seeded), nozzle meter readings and the meter reading permissions |
| `V12__nozzle_maintenance.sql` ✔ | 11D | nozzle maintenance logs |
| `V13__suppliers_and_purchase_orders.sql` ✔ | 12A | suppliers, purchase_orders, purchase_order_items, `purchase_order_number_seq`, supplier/PO permissions |
| `V14__fuel_purchases.sql` ✔ | 12B | fuel_purchases, stock ledger reference link & `PURCHASE` movement type, `PURCHASE_RECEIVE` & `PURCHASE_PAYMENT_MANAGE` |
| `V15__customers_and_sales.sql` ✔ | 13A–13C | customers, sales, sale_items, payments, `sale_number_seq`, ledger `SALE`/`SALE_REVERSAL`, sale permissions |
| `V16__employees.sql` | 14 | employees |
| `V17__attendance.sql` | 15A | attendance |
| `V18__leave_management.sql` | 16A | leave_types, leave_balances, leave_requests |
| `V19__notifications.sql` | 16B | notifications |
| `V20__feedback_and_complaints.sql` | 17 | feedback, complaint_categories, complaints |
| `V21__expenses.sql` | 18 | expense_categories, expenses |
| `V22__sample_data.sql` | 19 | Realistic demo data for dashboards and reports (dev profile only) |

Ordering notes: `shifts` is created with the meter readings (V11) because they reference it;
`sales.attendant_employee_id` gets its FK in V16 when `employees` exists. Phase 10C took V8 for
stock adjustments, Phase 11 split into four migrations (11A–11D) and Phase 12 split into V13/V14,
so planned migration numbers shifted accordingly. Phases 12B and 13A replace
`fuel_stock_transactions_type_check` and `fuel_stock_transactions_sign_check` again in their own
migrations (drop + add; applied migrations stay untouched).

Note on V1 and V2: their comments mention "V11" (leave-overlap constraint) and "V3" (permission
seed), which are V17 and V4 after the renumberings (7C, 10A, 10C, 11A and 11C). The comments are deliberately left as they are:
an applied migration must never change (Flyway verifies each file's checksum at startup), not even
in a comment.