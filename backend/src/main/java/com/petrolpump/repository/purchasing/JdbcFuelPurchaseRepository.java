package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.FuelPurchase;
import com.petrolpump.entity.FuelPurchaseRestorer;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;
import com.petrolpump.repository.jdbc.SqlLike;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link FuelPurchaseRepository}. */
public final class JdbcFuelPurchaseRepository implements FuelPurchaseRepository {

    private static final String COLUMNS = "id, supplier_id, purchase_order_id, fuel_category_id, tank_id, "
            + "invoice_number, invoice_date, quantity_litres, unit_price, tax_rate, taxable_amount, tax_amount, "
            + "total_amount, payment_status, paid_amount, payment_reference, paid_at, notes, received_at, "
            + "received_by, updated_by, created_at, updated_at";

    private static final RowMapper<FuelPurchase> ROW = (rs, row) -> FuelPurchaseRestorer.restore(
            rs.getLong("id"), rs.getLong("supplier_id"), Columns.longOrNull(rs, "purchase_order_id"),
            rs.getLong("fuel_category_id"), rs.getLong("tank_id"), rs.getString("invoice_number"),
            Columns.localDate(rs, "invoice_date"), Columns.decimal(rs, "quantity_litres"),
            Columns.decimal(rs, "unit_price"), Columns.decimal(rs, "tax_rate"),
            Columns.enumValue(rs, "payment_status", PaymentStatus.class), Columns.decimal(rs, "paid_amount"),
            rs.getString("payment_reference"), Columns.instant(rs, "paid_at"), rs.getString("notes"),
            Columns.instant(rs, "received_at"), rs.getLong("received_by"), Columns.longOrNull(rs, "updated_by"),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcFuelPurchaseRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public FuelPurchase save(FuelPurchase purchase) {
        Objects.requireNonNull(purchase, "purchase");
        if (purchase.isNew()) {
            purchase.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO fuel_purchases (supplier_id, purchase_order_id, fuel_category_id, tank_id,
                                                invoice_number, invoice_date, quantity_litres, unit_price, tax_rate,
                                                taxable_amount, tax_amount, total_amount, payment_status, paid_amount,
                                                payment_reference, paid_at, notes, received_at, received_by, updated_by,
                                                created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    purchase.supplierId(), purchase.purchaseOrderId(), purchase.fuelCategoryId(), purchase.tankId(),
                    purchase.invoiceNumber(), purchase.invoiceDate(), purchase.quantityLitres(), purchase.unitPrice(),
                    purchase.taxRate(), purchase.taxableAmount(), purchase.taxAmount(), purchase.totalAmount(),
                    purchase.paymentStatus(), purchase.paidAmount(), purchase.paymentReference(), purchase.paidAt(),
                    purchase.notes(), purchase.receivedAt(), purchase.receivedBy(), purchase.updatedBy(),
                    purchase.createdAt(), purchase.updatedAt());
            purchase.assignId(id);
            return findById(id).orElseThrow();
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE fuel_purchases
                   SET payment_status = ?, paid_amount = ?, payment_reference = ?, paid_at = ?, updated_by = ?, updated_at = ?
                 WHERE id = ?""",
                purchase.paymentStatus(), purchase.paidAmount(), purchase.paymentReference(), purchase.paidAt(),
                purchase.updatedBy(), now, purchase.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("FuelPurchase", purchase.id());
        }
        purchase.markUpdated(now);
        return findById(purchase.id()).orElseThrow();
    }

    @Override
    public Optional<FuelPurchase> findById(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_purchases WHERE id = ?", ROW, id);
    }

    @Override
    public Optional<FuelPurchase> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_purchases WHERE id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public boolean existsBySupplierAndInvoice(long supplierId, String invoiceNumber) {
        return jdbc.queryForLong(
                "SELECT count(*) FROM fuel_purchases WHERE supplier_id = ? AND invoice_number = ?",
                supplierId, FuelPurchase.normalizeInvoiceNumber(invoiceNumber)) > 0;
    }

    @Override
    public Map<Long, BigDecimal> sumReceivedByFuelForOrder(long purchaseOrderId) {
        List<Map.Entry<Long, BigDecimal>> rows = jdbc.query("""
                SELECT fuel_category_id, COALESCE(SUM(quantity_litres), 0) AS received_litres
                  FROM fuel_purchases
                 WHERE purchase_order_id = ?
                 GROUP BY fuel_category_id
                 ORDER BY fuel_category_id""",
                (rs, row) -> Map.entry(rs.getLong("fuel_category_id"), Columns.decimal(rs, "received_litres")),
                purchaseOrderId);
        Map<Long, BigDecimal> sums = new LinkedHashMap<>();
        rows.forEach(entry -> sums.put(entry.getKey(), entry.getValue()));
        return sums;
    }

    @Override
    public Page<FuelPurchase> search(Long supplierId, Long purchaseOrderId, Long fuelCategoryId, Long tankId,
                                     PaymentStatus paymentStatus, LocalDate from, LocalDate to, String term,
                                     PageRequest request) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> params = new ArrayList<>();
        if (supplierId != null) {
            where.append(" AND supplier_id = ?");
            params.add(supplierId);
        }
        if (purchaseOrderId != null) {
            where.append(" AND purchase_order_id = ?");
            params.add(purchaseOrderId);
        }
        if (fuelCategoryId != null) {
            where.append(" AND fuel_category_id = ?");
            params.add(fuelCategoryId);
        }
        if (tankId != null) {
            where.append(" AND tank_id = ?");
            params.add(tankId);
        }
        if (paymentStatus != null) {
            where.append(" AND payment_status = ?");
            params.add(paymentStatus);
        }
        if (from != null) {
            where.append(" AND invoice_date >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND invoice_date <= ?");
            params.add(to);
        }
        if (term != null && !term.isBlank()) {
            where.append(" AND invoice_number LIKE ?" + SqlLike.ESCAPE_CLAUSE);
            params.add(SqlLike.contains(term.strip().toUpperCase(Locale.ROOT)));
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM fuel_purchases" + where,
                "SELECT count(*) FROM fuel_purchases" + where, ROW, request, SORT_FIELDS, params.toArray());
    }
}
