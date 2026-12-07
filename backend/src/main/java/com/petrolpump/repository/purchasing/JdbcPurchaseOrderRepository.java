package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.PurchaseOrderItem;
import com.petrolpump.entity.PurchaseOrderRestorer;
import com.petrolpump.enums.PurchaseOrderStatus;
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
import java.util.StringJoiner;

/**
 * JDBC implementation of {@link PurchaseOrderRepository}.
 *
 * <p>Demonstrates one-to-many persistence: child {@code purchase_order_items} are inserted in a
 * single JDBC batch and loaded across paged searches with one {@code IN (...)} query (no N+1).
 */
public final class JdbcPurchaseOrderRepository implements PurchaseOrderRepository {

    private static final String HEADER_COLUMNS = "id, po_number, supplier_id, order_date, expected_delivery_date, status, "
            + "taxable_amount, tax_amount, total_amount, notes, created_by, submitted_at, cancelled_at, "
            + "cancellation_reason, created_at, updated_at";

    private static final String ITEM_COLUMNS = "id, purchase_order_id, line_number, fuel_category_id, quantity_litres, "
            + "unit_price, tax_rate, taxable_amount, tax_amount, line_total";

    private record HeaderRow(long id, String poNumber, long supplierId, LocalDate orderDate, LocalDate expectedDeliveryDate,
                             PurchaseOrderStatus status, String notes, long createdBy, Instant submittedAt,
                             Instant cancelledAt, String cancellationReason, Instant createdAt, Instant updatedAt) {
        PurchaseOrder toEntity(List<PurchaseOrderItem> items) {
            return PurchaseOrderRestorer.restore(id, poNumber, supplierId, orderDate, expectedDeliveryDate, status, notes,
                    createdBy, submittedAt, cancelledAt, cancellationReason, createdAt, updatedAt, items);
        }
    }

    private record PersistedItem(long purchaseOrderId, PurchaseOrderItem item) {
    }

    private static final RowMapper<HeaderRow> HEADER_ROW = (rs, row) -> new HeaderRow(
            rs.getLong("id"), rs.getString("po_number"), rs.getLong("supplier_id"), Columns.localDate(rs, "order_date"),
            Columns.localDate(rs, "expected_delivery_date"), Columns.enumValue(rs, "status", PurchaseOrderStatus.class),
            rs.getString("notes"), rs.getLong("created_by"), Columns.instant(rs, "submitted_at"),
            Columns.instant(rs, "cancelled_at"), rs.getString("cancellation_reason"),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private static final RowMapper<PersistedItem> ITEM_ROW = (rs, row) -> new PersistedItem(
            rs.getLong("purchase_order_id"),
            new PurchaseOrderItem(rs.getLong("id"), rs.getInt("line_number"), rs.getLong("fuel_category_id"),
                    Columns.decimal(rs, "quantity_litres"), Columns.decimal(rs, "unit_price"),
                    Columns.decimal(rs, "tax_rate"), Columns.decimal(rs, "taxable_amount"),
                    Columns.decimal(rs, "tax_amount"), Columns.decimal(rs, "line_total")));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcPurchaseOrderRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String nextPoNumber(LocalDate orderDate) {
        Objects.requireNonNull(orderDate, "orderDate");
        long seq = jdbc.queryForLong("SELECT nextval('purchase_order_number_seq')");
        return String.format("PO-%d-%04d", orderDate.getYear(), seq);
    }

    @Override
    public PurchaseOrder save(PurchaseOrder order) {
        Objects.requireNonNull(order, "order");
        if (order.isNew()) {
            order.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO purchase_orders (po_number, supplier_id, order_date, expected_delivery_date, status,
                                                 taxable_amount, tax_amount, total_amount, notes, created_by,
                                                 submitted_at, cancelled_at, cancellation_reason, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    order.poNumber(), order.supplierId(), order.orderDate(), order.expectedDeliveryDate(), order.status(),
                    order.taxableAmount(), order.taxAmount(), order.totalAmount(), order.notes(), order.createdBy(),
                    order.submittedAt(), order.cancelledAt(), order.cancellationReason(),
                    order.createdAt(), order.updatedAt());
            order.assignId(id);
            insertItems(id, order.items());
            return findById(id).orElseThrow();
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE purchase_orders
                   SET supplier_id = ?, order_date = ?, expected_delivery_date = ?, status = ?,
                       taxable_amount = ?, tax_amount = ?, total_amount = ?, notes = ?,
                       submitted_at = ?, cancelled_at = ?, cancellation_reason = ?, updated_at = ?
                 WHERE id = ?""",
                order.supplierId(), order.orderDate(), order.expectedDeliveryDate(), order.status(),
                order.taxableAmount(), order.taxAmount(), order.totalAmount(), order.notes(),
                order.submittedAt(), order.cancelledAt(), order.cancellationReason(), now, order.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("PurchaseOrder", order.id());
        }
        order.markUpdated(now);
        if (order.items().stream().anyMatch(item -> item.id() == null)) {
            jdbc.update("DELETE FROM purchase_order_items WHERE purchase_order_id = ?", order.id());
            insertItems(order.id(), order.items());
        }
        return findById(order.id()).orElseThrow();
    }

    private void insertItems(long purchaseOrderId, List<PurchaseOrderItem> items) {
        List<Object[]> rows = new ArrayList<>(items.size());
        for (PurchaseOrderItem item : items) {
            rows.add(new Object[] {
                    purchaseOrderId, item.lineNumber(), item.fuelCategoryId(), item.quantityLitres(),
                    item.unitPrice(), item.taxRate(), item.taxableAmount(), item.taxAmount(), item.lineTotal()
            });
        }
        jdbc.batchUpdate("""
                INSERT INTO purchase_order_items (purchase_order_id, line_number, fuel_category_id, quantity_litres,
                                                  unit_price, tax_rate, taxable_amount, tax_amount, line_total)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", rows);
    }

    @Override
    public Optional<PurchaseOrder> findById(long id) {
        return jdbc.queryForOptional("SELECT " + HEADER_COLUMNS + " FROM purchase_orders WHERE id = ?", HEADER_ROW, id)
                .map(header -> header.toEntity(loadItems(id)));
    }

    @Override
    public Optional<PurchaseOrder> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + HEADER_COLUMNS + " FROM purchase_orders WHERE id = ? FOR UPDATE", HEADER_ROW, id)
                .map(header -> header.toEntity(loadItems(id)));
    }

    @Override
    public boolean existsByPoNumber(String poNumber, Long excludingId) {
        return jdbc.queryForLong("SELECT count(*) FROM purchase_orders WHERE po_number = ? AND id <> ?",
                PurchaseOrder.normalizePoNumber(poNumber), excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public Page<PurchaseOrder> search(Long supplierId, PurchaseOrderStatus status, LocalDate from, LocalDate to, String term,
                                      PageRequest request) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> params = new ArrayList<>();
        if (supplierId != null) {
            where.append(" AND supplier_id = ?");
            params.add(supplierId);
        }
        if (status != null) {
            where.append(" AND status = ?");
            params.add(status);
        }
        if (from != null) {
            where.append(" AND order_date >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND order_date <= ?");
            params.add(to);
        }
        if (term != null && !term.isBlank()) {
            where.append(" AND po_number LIKE ?" + SqlLike.ESCAPE_CLAUSE);
            params.add(SqlLike.contains(term.strip().toUpperCase(Locale.ROOT)));
        }
        Page<HeaderRow> page = jdbc.queryPage("SELECT " + HEADER_COLUMNS + " FROM purchase_orders" + where,
                "SELECT count(*) FROM purchase_orders" + where, HEADER_ROW, request, SORT_FIELDS, params.toArray());
        if (page.content().isEmpty()) {
            return new Page<>(List.of(), request, page.totalElements());
        }
        Map<Long, List<PurchaseOrderItem>> itemsByOrder = loadItemsByOrderIds(
                page.content().stream().map(HeaderRow::id).toList());
        return page.map(header -> header.toEntity(itemsByOrder.getOrDefault(header.id(), List.of())));
    }

    private List<PurchaseOrderItem> loadItems(long orderId) {
        return jdbc.query("SELECT " + ITEM_COLUMNS + " FROM purchase_order_items WHERE purchase_order_id = ? ORDER BY line_number",
                ITEM_ROW, orderId).stream().map(PersistedItem::item).toList();
    }

    private Map<Long, List<PurchaseOrderItem>> loadItemsByOrderIds(List<Long> orderIds) {
        StringJoiner placeholders = new StringJoiner(", ");
        orderIds.forEach(ignored -> placeholders.add("?"));
        List<PersistedItem> rows = jdbc.query("SELECT " + ITEM_COLUMNS + " FROM purchase_order_items WHERE purchase_order_id IN ("
                + placeholders + ") ORDER BY purchase_order_id, line_number", ITEM_ROW, orderIds.toArray());
        Map<Long, List<PurchaseOrderItem>> grouped = new LinkedHashMap<>();
        for (PersistedItem row : rows) {
            grouped.computeIfAbsent(row.purchaseOrderId(), ignored -> new ArrayList<>()).add(row.item());
        }
        return grouped;
    }
}
