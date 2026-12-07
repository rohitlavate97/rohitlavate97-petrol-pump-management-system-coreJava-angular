package com.petrolpump.repository.sale;

import com.petrolpump.entity.Payment;
import com.petrolpump.entity.Sale;
import com.petrolpump.entity.SaleItem;
import com.petrolpump.entity.SaleRestorer;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;
import com.petrolpump.repository.jdbc.SqlLike;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;

/**
 * JDBC implementation of {@link SaleRepository}.
 *
 * <p>Uses {@code jdbc.batchUpdate} for inserting {@code sale_items} and {@code payments}, and
 * batched {@code IN (...)} queries across paged searches to prevent N+1 queries.
 */
public final class JdbcSaleRepository implements SaleRepository {

    private static final String HEADER_COLUMNS = "s.id, s.sale_number, s.idempotency_key, s.request_hash, s.sale_time, "
            + "s.business_date, s.customer_id, s.attendant_employee_id, s.shift_id, s.total_amount, s.status, "
            + "s.cancelled_at, s.cancelled_by, s.cancellation_reason, s.created_by, s.created_at, s.updated_at";

    private static final String ITEM_COLUMNS = "id, sale_id, line_number, nozzle_id, tank_id, fuel_category_id, "
            + "quantity_litres, unit_price, line_amount";

    private static final String PAYMENT_COLUMNS = "id, sale_id, line_number, method, amount, reference_number, paid_at";

    private record HeaderRow(long id, String saleNumber, String idempotencyKey, String requestHash, Instant saleTime,
                             LocalDate businessDate, Long customerId, Long attendantEmployeeId, long shiftId,
                             SaleStatus status, Instant cancelledAt, Long cancelledBy, String cancellationReason,
                             long createdBy, Instant createdAt, Instant updatedAt) {
        Sale toEntity(List<SaleItem> items, List<Payment> payments) {
            return SaleRestorer.restore(id, saleNumber, idempotencyKey, requestHash, saleTime, businessDate,
                    customerId, attendantEmployeeId, shiftId, status, cancelledAt, cancelledBy, cancellationReason,
                    createdBy, createdAt, updatedAt, items, payments);
        }
    }

    private record PersistedItem(long saleId, SaleItem item) {
    }

    private record PersistedPayment(long saleId, Payment payment) {
    }

    private record DailyCounts(long completedCount, long cancelledCount, BigDecimal totalAmount) {
    }

    private static final RowMapper<HeaderRow> HEADER_ROW = (rs, row) -> new HeaderRow(
            rs.getLong("id"), rs.getString("sale_number"), rs.getString("idempotency_key"),
            rs.getString("request_hash"), Columns.instant(rs, "sale_time"), Columns.localDate(rs, "business_date"),
            Columns.longOrNull(rs, "customer_id"), Columns.longOrNull(rs, "attendant_employee_id"),
            rs.getLong("shift_id"), Columns.enumValue(rs, "status", SaleStatus.class),
            Columns.instant(rs, "cancelled_at"), Columns.longOrNull(rs, "cancelled_by"),
            rs.getString("cancellation_reason"), rs.getLong("created_by"),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private static final RowMapper<PersistedItem> ITEM_ROW = (rs, row) -> new PersistedItem(
            rs.getLong("sale_id"),
            new SaleItem(rs.getLong("id"), rs.getInt("line_number"), rs.getLong("nozzle_id"),
                    rs.getLong("tank_id"), rs.getLong("fuel_category_id"),
                    Columns.decimal(rs, "quantity_litres"), Columns.decimal(rs, "unit_price"),
                    Columns.decimal(rs, "line_amount")));

    private static final RowMapper<PersistedPayment> PAYMENT_ROW = (rs, row) -> new PersistedPayment(
            rs.getLong("sale_id"),
            new Payment(rs.getLong("id"), rs.getInt("line_number"),
                    Columns.enumValue(rs, "method", PaymentMethod.class),
                    Columns.decimal(rs, "amount"), rs.getString("reference_number"),
                    Columns.instant(rs, "paid_at")));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcSaleRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String nextSaleNumber(LocalDate businessDate) {
        Objects.requireNonNull(businessDate, "businessDate");
        long seq = jdbc.queryForLong("SELECT nextval('sale_number_seq')");
        return String.format("SALE-%d-%06d", businessDate.getYear(), seq);
    }

    @Override
    public Sale save(Sale sale) {
        Objects.requireNonNull(sale, "sale");
        if (sale.isNew()) {
            sale.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO sales (sale_number, idempotency_key, request_hash, sale_time, business_date,
                                       customer_id, attendant_employee_id, shift_id, total_amount, status,
                                       cancelled_at, cancelled_by, cancellation_reason, created_by, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    sale.saleNumber(), sale.idempotencyKey(), sale.requestHash(), sale.saleTime(), sale.businessDate(),
                    sale.customerId(), sale.attendantEmployeeId(), sale.shiftId(), sale.totalAmount(), sale.status(),
                    sale.cancelledAt(), sale.cancelledBy(), sale.cancellationReason(), sale.createdBy(),
                    sale.createdAt(), sale.updatedAt());
            sale.assignId(id);
            insertItems(id, sale.items());
            insertPayments(id, sale.payments());
            return findById(id).orElseThrow();
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE sales
                   SET status = ?, cancelled_at = ?, cancelled_by = ?, cancellation_reason = ?, updated_at = ?
                 WHERE id = ?""",
                sale.status(), sale.cancelledAt(), sale.cancelledBy(), sale.cancellationReason(), now, sale.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("Sale", sale.id());
        }
        sale.markUpdated(now);
        return findById(sale.id()).orElseThrow();
    }

    private void insertItems(long saleId, List<SaleItem> items) {
        List<Object[]> rows = new ArrayList<>(items.size());
        for (SaleItem item : items) {
            rows.add(new Object[] {
                    saleId, item.lineNumber(), item.nozzleId(), item.tankId(), item.fuelCategoryId(),
                    item.quantityLitres(), item.unitPrice(), item.lineAmount()
            });
        }
        jdbc.batchUpdate("""
                INSERT INTO sale_items (sale_id, line_number, nozzle_id, tank_id, fuel_category_id,
                                        quantity_litres, unit_price, line_amount)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", rows);
    }

    private void insertPayments(long saleId, List<Payment> payments) {
        List<Object[]> rows = new ArrayList<>(payments.size());
        for (Payment payment : payments) {
            rows.add(new Object[] {
                    saleId, payment.lineNumber(), payment.method(), payment.amount(),
                    payment.referenceNumber(), payment.paidAt()
            });
        }
        jdbc.batchUpdate("""
                INSERT INTO payments (sale_id, line_number, method, amount, reference_number, paid_at)
                VALUES (?, ?, ?, ?, ?, ?)""", rows);
    }

    @Override
    public Optional<Sale> findById(long id) {
        return jdbc.queryForOptional("SELECT " + HEADER_COLUMNS + " FROM sales s WHERE s.id = ?", HEADER_ROW, id)
                .map(header -> header.toEntity(loadItems(id), loadPayments(id)));
    }

    @Override
    public Optional<Sale> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + HEADER_COLUMNS + " FROM sales s WHERE s.id = ? FOR UPDATE", HEADER_ROW, id)
                .map(header -> header.toEntity(loadItems(id), loadPayments(id)));
    }

    @Override
    public Optional<Sale> findByIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        return jdbc.queryForOptional("SELECT " + HEADER_COLUMNS + " FROM sales s WHERE s.idempotency_key = ?",
                HEADER_ROW, idempotencyKey.strip())
                .map(header -> header.toEntity(loadItems(header.id()), loadPayments(header.id())));
    }

    @Override
    public Page<Sale> search(Long createdBy, Long customerId, Long shiftId, Long fuelCategoryId, SaleStatus status,
                             LocalDate from, LocalDate to, String term, PageRequest request) {
        StringBuilder fromJoin = new StringBuilder(" FROM sales s LEFT JOIN customers c ON c.id = s.customer_id");
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> params = new ArrayList<>();
        if (createdBy != null) {
            where.append(" AND s.created_by = ?");
            params.add(createdBy);
        }
        if (customerId != null) {
            where.append(" AND s.customer_id = ?");
            params.add(customerId);
        }
        if (shiftId != null) {
            where.append(" AND s.shift_id = ?");
            params.add(shiftId);
        }
        if (fuelCategoryId != null) {
            where.append(" AND EXISTS (SELECT 1 FROM sale_items si WHERE si.sale_id = s.id AND si.fuel_category_id = ?)");
            params.add(fuelCategoryId);
        }
        if (status != null) {
            where.append(" AND s.status = ?");
            params.add(status);
        }
        if (from != null) {
            where.append(" AND s.business_date >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND s.business_date <= ?");
            params.add(to);
        }
        if (term != null && !term.isBlank()) {
            String stripped = term.strip();
            String likeUpper = SqlLike.contains(stripped.toUpperCase(Locale.ROOT));
            String likeLower = SqlLike.contains(stripped.toLowerCase(Locale.ROOT));
            where.append(" AND (s.sale_number LIKE ?" + SqlLike.ESCAPE_CLAUSE
                    + " OR COALESCE(c.phone, '') LIKE ?" + SqlLike.ESCAPE_CLAUSE
                    + " OR COALESCE(c.vehicle_number, '') LIKE ?" + SqlLike.ESCAPE_CLAUSE
                    + " OR lower(COALESCE(c.name, '')) LIKE ?" + SqlLike.ESCAPE_CLAUSE + ")");
            params.add(likeUpper);
            params.add(SqlLike.contains(stripped));
            params.add(likeUpper);
            params.add(likeLower);
        }
        Page<HeaderRow> page = jdbc.queryPage("SELECT " + HEADER_COLUMNS + fromJoin + where,
                "SELECT count(*)" + fromJoin + where, HEADER_ROW, request, SORT_FIELDS, params.toArray());
        if (page.content().isEmpty()) {
            return new Page<>(List.of(), request, page.totalElements());
        }
        List<Long> ids = page.content().stream().map(HeaderRow::id).toList();
        Map<Long, List<SaleItem>> itemsBySale = loadItemsBySaleIds(ids);
        Map<Long, List<Payment>> paymentsBySale = loadPaymentsBySaleIds(ids);
        return page.map(h -> h.toEntity(
                itemsBySale.getOrDefault(h.id(), List.of()),
                paymentsBySale.getOrDefault(h.id(), List.of())));
    }

    @Override
    public DailySummary summarizeDaily(LocalDate businessDate) {
        Objects.requireNonNull(businessDate, "businessDate");
        DailyCounts counts = jdbc.queryForObject("""
                SELECT COALESCE(count(*) FILTER (WHERE status = 'COMPLETED'), 0) AS completed_count,
                       COALESCE(count(*) FILTER (WHERE status = 'CANCELLED'), 0) AS cancelled_count,
                       COALESCE(SUM(total_amount) FILTER (WHERE status = 'COMPLETED'), 0) AS total_amount
                  FROM sales
                 WHERE business_date = ?""",
                (rs, row) -> new DailyCounts(
                        rs.getLong("completed_count"),
                        rs.getLong("cancelled_count"),
                        Columns.decimal(rs, "total_amount").setScale(SaleItem.MONEY_SCALE, RoundingMode.UNNECESSARY)),
                businessDate);

        List<FuelTotal> byFuel = jdbc.query("""
                SELECT si.fuel_category_id,
                       COALESCE(SUM(si.quantity_litres), 0) AS total_litres,
                       COALESCE(SUM(si.line_amount), 0) AS total_amount
                  FROM sale_items si
                  JOIN sales s ON s.id = si.sale_id
                 WHERE s.business_date = ? AND s.status = 'COMPLETED'
                 GROUP BY si.fuel_category_id
                 ORDER BY si.fuel_category_id""",
                (rs, row) -> new FuelTotal(
                        rs.getLong("fuel_category_id"),
                        Columns.decimal(rs, "total_litres").setScale(SaleItem.QUANTITY_SCALE, RoundingMode.UNNECESSARY),
                        Columns.decimal(rs, "total_amount").setScale(SaleItem.MONEY_SCALE, RoundingMode.UNNECESSARY)),
                businessDate);

        List<PaymentTotal> byMethod = jdbc.query("""
                SELECT p.method,
                       count(*) AS payment_count,
                       COALESCE(SUM(p.amount), 0) AS total_amount
                  FROM payments p
                  JOIN sales s ON s.id = p.sale_id
                 WHERE s.business_date = ? AND s.status = 'COMPLETED'
                 GROUP BY p.method
                 ORDER BY p.method""",
                (rs, row) -> new PaymentTotal(
                        Columns.enumValue(rs, "method", PaymentMethod.class),
                        rs.getLong("payment_count"),
                        Columns.decimal(rs, "total_amount").setScale(SaleItem.MONEY_SCALE, RoundingMode.UNNECESSARY)),
                businessDate);

        BigDecimal totalLitres = byFuel.stream()
                .map(FuelTotal::litres)
                .reduce(BigDecimal.ZERO.setScale(SaleItem.QUANTITY_SCALE, RoundingMode.UNNECESSARY), BigDecimal::add);

        return new DailySummary(businessDate, counts.completedCount(), counts.cancelledCount(),
                totalLitres, counts.totalAmount(), byFuel, byMethod);
    }

    @Override
    public Map<NozzleShiftKey, BigDecimal> sumCompletedLitresByNozzleShift(Collection<NozzleShiftKey> keys) {
        if (keys == null || keys.isEmpty()) {
            return Map.of();
        }
        Set<NozzleShiftKey> wanted = Set.copyOf(keys);
        List<Long> nozzleIds = wanted.stream().map(NozzleShiftKey::nozzleId).distinct().toList();
        LocalDate minDate = wanted.stream().map(NozzleShiftKey::businessDate).min(LocalDate::compareTo).orElseThrow();
        LocalDate maxDate = wanted.stream().map(NozzleShiftKey::businessDate).max(LocalDate::compareTo).orElseThrow();

        StringJoiner placeholders = new StringJoiner(", ");
        nozzleIds.forEach(ignored -> placeholders.add("?"));
        List<Object> params = new ArrayList<>(nozzleIds);
        params.add(minDate);
        params.add(maxDate);

        List<Map.Entry<NozzleShiftKey, BigDecimal>> rows = jdbc.query(
                "SELECT si.nozzle_id, s.business_date, s.shift_id, COALESCE(SUM(si.quantity_litres), 0) AS total_litres "
                        + "FROM sale_items si JOIN sales s ON s.id = si.sale_id "
                        + "WHERE s.status = 'COMPLETED' AND si.nozzle_id IN (" + placeholders + ") "
                        + "AND s.business_date >= ? AND s.business_date <= ? "
                        + "GROUP BY si.nozzle_id, s.business_date, s.shift_id",
                (rs, row) -> Map.entry(
                        new NozzleShiftKey(rs.getLong("nozzle_id"), Columns.localDate(rs, "business_date"), rs.getLong("shift_id")),
                        Columns.decimal(rs, "total_litres").setScale(SaleItem.QUANTITY_SCALE, RoundingMode.UNNECESSARY)),
                params.toArray());

        Map<NozzleShiftKey, BigDecimal> result = new LinkedHashMap<>();
        for (Map.Entry<NozzleShiftKey, BigDecimal> entry : rows) {
            if (wanted.contains(entry.getKey())) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    @Override
    public boolean existsItemForFuelCategory(long fuelCategoryId) {
        return jdbc.queryForLong("SELECT count(*) FROM sale_items WHERE fuel_category_id = ?", fuelCategoryId) > 0;
    }

    private List<SaleItem> loadItems(long saleId) {
        return jdbc.query("SELECT " + ITEM_COLUMNS + " FROM sale_items WHERE sale_id = ? ORDER BY line_number",
                ITEM_ROW, saleId).stream().map(PersistedItem::item).toList();
    }

    private List<Payment> loadPayments(long saleId) {
        return jdbc.query("SELECT " + PAYMENT_COLUMNS + " FROM payments WHERE sale_id = ? ORDER BY line_number",
                PAYMENT_ROW, saleId).stream().map(PersistedPayment::payment).toList();
    }

    private Map<Long, List<SaleItem>> loadItemsBySaleIds(List<Long> saleIds) {
        StringJoiner placeholders = new StringJoiner(", ");
        saleIds.forEach(ignored -> placeholders.add("?"));
        List<PersistedItem> rows = jdbc.query("SELECT " + ITEM_COLUMNS + " FROM sale_items WHERE sale_id IN ("
                + placeholders + ") ORDER BY sale_id, line_number", ITEM_ROW, saleIds.toArray());
        Map<Long, List<SaleItem>> grouped = new LinkedHashMap<>();
        rows.forEach(r -> grouped.computeIfAbsent(r.saleId(), ignored -> new ArrayList<>()).add(r.item()));
        return grouped;
    }

    private Map<Long, List<Payment>> loadPaymentsBySaleIds(List<Long> saleIds) {
        StringJoiner placeholders = new StringJoiner(", ");
        saleIds.forEach(ignored -> placeholders.add("?"));
        List<PersistedPayment> rows = jdbc.query("SELECT " + PAYMENT_COLUMNS + " FROM payments WHERE sale_id IN ("
                + placeholders + ") ORDER BY sale_id, line_number", PAYMENT_ROW, saleIds.toArray());
        Map<Long, List<Payment>> grouped = new LinkedHashMap<>();
        rows.forEach(r -> grouped.computeIfAbsent(r.saleId(), ignored -> new ArrayList<>()).add(r.payment()));
        return grouped;
    }
}
