package com.petrolpump.repository.reading;

import com.petrolpump.entity.MeterReading;
import com.petrolpump.entity.MeterReadingRestorer;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.SortFields;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link MeterReadingRepository}; the generated columns are read by queries, never written. */
public final class JdbcMeterReadingRepository implements MeterReadingRepository {

    private static final String COLUMNS = "id, nozzle_id, shift_id, reading_date, previous_reading, opening_reading, closing_reading, "
            + "opened_by, opened_at, closed_by, closed_at, created_at, updated_at";
    private static final String QUALIFIED_COLUMNS = "r.id, r.nozzle_id, r.shift_id, r.reading_date, r.previous_reading, "
            + "r.opening_reading, r.closing_reading, r.opened_by, r.opened_at, r.closed_by, r.closed_at, r.created_at, r.updated_at";

    static final RowMapper<MeterReading> ROW = (rs, row) -> MeterReadingRestorer.restore(
            rs.getLong("id"), rs.getLong("nozzle_id"), rs.getLong("shift_id"), Columns.localDate(rs, "reading_date"),
            rs.getBigDecimal("previous_reading"), rs.getBigDecimal("opening_reading"), rs.getBigDecimal("closing_reading"),
            rs.getLong("opened_by"), Columns.instant(rs, "opened_at"), Columns.longOrNull(rs, "closed_by"),
            Columns.instant(rs, "closed_at"), Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcMeterReadingRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public MeterReading save(MeterReading reading) {
        Objects.requireNonNull(reading, "reading");
        if (reading.isNew()) {
            reading.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO nozzle_meter_readings (nozzle_id, shift_id, reading_date, previous_reading, opening_reading,
                                                       opened_by, opened_at, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    reading.nozzleId(), reading.shiftId(), reading.readingDate(), reading.previousReading(),
                    reading.openingReading(), reading.openedBy(), reading.openedAt(), reading.createdAt(), reading.updatedAt());
            reading.assignId(id);
            return reading;
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE nozzle_meter_readings
                   SET opening_reading = ?, closing_reading = ?, closed_by = ?, closed_at = ?, updated_at = ?
                 WHERE id = ?""",
                reading.openingReading(), reading.closingReading(), reading.closedBy(), reading.closedAt(), now, reading.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("MeterReading", reading.id());
        }
        reading.markUpdated(now);
        return reading;
    }

    @Override
    public Optional<MeterReading> findById(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM nozzle_meter_readings WHERE id = ?", ROW, id);
    }

    @Override
    public Optional<MeterReading> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM nozzle_meter_readings WHERE id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public Optional<MeterReading> findOpenByNozzle(long nozzleId) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM nozzle_meter_readings WHERE nozzle_id = ? AND closing_reading IS NULL",
                ROW, nozzleId);
    }

    @Override
    public Optional<MeterReading> findLatestByNozzle(long nozzleId) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM nozzle_meter_readings WHERE nozzle_id = ?"
                + " ORDER BY opened_at DESC, id DESC LIMIT 1", ROW, nozzleId);
    }

    @Override
    public boolean existsForShift(long nozzleId, LocalDate readingDate, long shiftId) {
        return jdbc.queryForLong("SELECT count(*) FROM nozzle_meter_readings WHERE nozzle_id = ? AND reading_date = ? AND shift_id = ?",
                nozzleId, readingDate, shiftId) > 0;
    }

    @Override
    public Page<MeterReading> search(Long nozzleId, Long shiftId, LocalDate from, LocalDate to, MeterReadingStatus status,
                                     PageRequest request) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> params = new ArrayList<>();
        if (nozzleId != null) {
            where.append(" AND nozzle_id = ?");
            params.add(nozzleId);
        }
        if (shiftId != null) {
            where.append(" AND shift_id = ?");
            params.add(shiftId);
        }
        appendDates(where, params, from, to);
        if (status != null) {
            where.append(status == MeterReadingStatus.OPEN ? " AND closing_reading IS NULL" : " AND closing_reading IS NOT NULL");
        }
        return page(where, params, request);
    }

    /** Served by the partial index nozzle_meter_readings_gap_idx. */
    @Override
    public Page<MeterReading> findWithOpeningGap(LocalDate from, LocalDate to, PageRequest request) {
        StringBuilder where = new StringBuilder(" WHERE opening_gap_litres <> 0");
        List<Object> params = new ArrayList<>();
        appendDates(where, params, from, to);
        return page(where, params, request);
    }

    @Override
    public Page<MeterReading> findDiscrepancies(LocalDate from, LocalDate to, PageRequest request) {
        String fromClause = " FROM nozzle_meter_readings r LEFT JOIN ("
                + "SELECT si.nozzle_id, s.business_date, s.shift_id, "
                + "COALESCE(SUM(si.quantity_litres), 0) AS recorded_sales_litres "
                + "FROM sale_items si JOIN sales s ON s.id = si.sale_id "
                + "WHERE s.status = 'COMPLETED' "
                + "GROUP BY si.nozzle_id, s.business_date, s.shift_id) sr "
                + "ON sr.nozzle_id = r.nozzle_id AND sr.business_date = r.reading_date AND sr.shift_id = r.shift_id";
        StringBuilder where = new StringBuilder(
                " WHERE (r.opening_gap_litres <> 0 OR (r.closing_reading IS NOT NULL"
                        + " AND r.dispensed_litres <> COALESCE(sr.recorded_sales_litres, 0)))");
        List<Object> params = new ArrayList<>();
        if (from != null) {
            where.append(" AND r.reading_date >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND r.reading_date <= ?");
            params.add(to);
        }
        SortFields qualifiedSort = SortFields.builder()
                .allow("readingDate", "r.reading_date")
                .allow("openedAt", "r.opened_at")
                .allow("id", "r.id")
                .defaultSort(SORT_FIELDS.defaultSort())
                .build();
        return jdbc.queryPage("SELECT " + QUALIFIED_COLUMNS + fromClause + where,
                "SELECT count(*)" + fromClause + where, ROW, request, qualifiedSort, params.toArray());
    }

    /** Business days are DATE values: no time zone conversion, both bounds inclusive. */
    private static void appendDates(StringBuilder where, List<Object> params, LocalDate from, LocalDate to) {
        if (from != null) {
            where.append(" AND reading_date >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND reading_date <= ?");
            params.add(to);
        }
    }

    private Page<MeterReading> page(StringBuilder where, List<Object> params, PageRequest request) {
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM nozzle_meter_readings" + where,
                "SELECT count(*) FROM nozzle_meter_readings" + where, ROW, request, SORT_FIELDS, params.toArray());
    }
}
