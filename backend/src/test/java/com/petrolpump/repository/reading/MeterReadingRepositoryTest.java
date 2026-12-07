package com.petrolpump.repository.reading;

import com.petrolpump.entity.MeterReading;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Repository semantics on the fakes; the SQL versions run in the PostgreSQL test. */
class MeterReadingRepositoryTest {

    private static final Instant AT = Instant.parse("2026-12-04T00:30:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);
    private static final PageRequest DEFAULT = new PageRequest(0, 20, MeterReadingRepository.SORT_FIELDS.defaultSort());

    private final InMemoryMeterReadingRepository readings = new InMemoryMeterReadingRepository(Clock.systemUTC());

    private MeterReading open(long nozzle, LocalDate day, long shift, String previous, String opening, int minutes) {
        return readings.save(new MeterReading(nozzle, shift, day, new BigDecimal(previous), new BigDecimal(opening), 9,
                AT.plusSeconds(minutes * 60L)));
    }

    private MeterReading close(MeterReading reading, String closing) {
        reading.close(new BigDecimal(closing), 9, AT);
        return readings.save(reading);
    }

    private static List<Long> ids(List<MeterReading> list) {
        return list.stream().map(MeterReading::id).toList();
    }

    @Test
    @DisplayName("one reading per nozzle, day and shift, and one open reading per nozzle - with the schema's names")
    void uniqueness() {
        MeterReading first = open(1, DAY, 1, "0", "0", 0);

        assertEquals("nozzle_meter_readings_one_open", assertThrows(DataIntegrityViolationException.class,
                () -> open(1, DAY, 2, "0", "0", 1)).constraint());
        close(first, "10");
        assertEquals("nozzle_meter_readings_shift_key", assertThrows(DataIntegrityViolationException.class,
                () -> open(1, DAY, 1, "10", "10", 2)).constraint());
        assertTrue(readings.existsForShift(1, DAY, 1));
        assertFalse(readings.existsForShift(1, DAY, 2));
        open(2, DAY, 1, "0", "0", 3);   // another nozzle, same shift
    }

    @Test
    @DisplayName("the open reading and the latest reading of a nozzle")
    void openAndLatest() {
        MeterReading morning = close(open(1, DAY, 1, "0", "0", 0), "10");
        MeterReading evening = open(1, DAY, 2, "10", "10", 480);

        assertEquals(evening.id(), readings.findOpenByNozzle(1).orElseThrow().id());
        assertEquals(evening.id(), readings.findLatestByNozzle(1).orElseThrow().id());
        assertTrue(readings.findOpenByNozzle(2).isEmpty());
        assertEquals(MeterReadingStatus.CLOSED, readings.findById(morning.id()).orElseThrow().status());
    }

    @Test
    @DisplayName("search by nozzle, shift, days and status, newest day first; the gap report lists only gaps")
    void search() {
        MeterReading yesterday = close(open(1, DAY.minusDays(1), 3, "0", "0", 0), "50");
        MeterReading today = open(1, DAY, 1, "50", "62.5", 600);
        MeterReading other = open(2, DAY, 1, "0", "0", 601);

        assertEquals(List.of(other.id(), today.id(), yesterday.id()), ids(readings.search(null, null, null, null, null, DEFAULT).content()));
        assertEquals(List.of(yesterday.id()), ids(readings.search(1L, null, null, DAY.minusDays(1), null, DEFAULT).content()));
        assertEquals(List.of(other.id(), today.id()), ids(readings.search(null, 1L, DAY, DAY, MeterReadingStatus.OPEN, DEFAULT).content()));
        assertEquals(List.of(yesterday.id()), ids(readings.search(null, null, null, null, MeterReadingStatus.CLOSED, DEFAULT).content()));
        assertEquals(List.of(today.id()), ids(readings.findWithOpeningGap(null, null, DEFAULT).content()));
        assertEquals(List.of(yesterday.id(), today.id(), other.id()), ids(readings.search(null, null, null, null, null,
                new PageRequest(0, 20, Sort.by(Sort.Order.asc("readingDate")))).content()));
    }
}
