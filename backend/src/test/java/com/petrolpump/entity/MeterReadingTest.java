package com.petrolpump.entity;

import com.petrolpump.enums.MeterReadingStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MeterReadingTest {

    private static final Instant AT = Instant.parse("2026-12-04T00:30:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);

    private static BigDecimal l(String value) {
        return new BigDecimal(value);
    }

    private static MeterReading open(String previous, String opening) {
        return new MeterReading(1, 1, DAY, l(previous), l(opening), 9, AT);
    }

    @Test
    @DisplayName("open: no gap when the opening continues from the last reading; readings kept at three decimals")
    void open() {
        MeterReading reading = open("1000", "1000");

        assertEquals(MeterReadingStatus.OPEN, reading.status());
        assertEquals(l("0.000"), reading.openingGapLitres());
        assertNull(reading.dispensedLitres());
        assertEquals(l("1000.000"), reading.latestValue());
    }

    @Test
    @DisplayName("an opening ahead of the last reading is a gap - fuel that went through the meter unrecorded")
    void gap() {
        assertEquals(l("12.500"), open("1000", "1012.5").openingGapLitres());
        assertThrows(IllegalArgumentException.class, () -> open("1000", "999.999"), "a totalizer never goes back");
        assertThrows(IllegalArgumentException.class, () -> open("1000", "1000.0001"), "never rounded");
    }

    @Test
    @DisplayName("close: dispensed = closing - opening, exactly; closing below opening or closing twice is refused")
    void close() {
        MeterReading reading = open("1000", "1000");

        assertThrows(IllegalArgumentException.class, () -> reading.close(l("999.999"), 9, AT));
        reading.close(l("1450.125"), 10, AT.plusSeconds(8 * 3600));

        assertEquals(MeterReadingStatus.CLOSED, reading.status());
        assertEquals(l("450.125"), reading.dispensedLitres());
        assertEquals(10L, reading.closedBy());
        assertEquals(l("1450.125"), reading.latestValue());
        assertThrows(IllegalStateException.class, () -> reading.close(l("1500"), 9, AT));
        MeterReading idle = open("5", "5");
        idle.close(l("5"), 9, AT);
        assertEquals(l("0.000"), idle.dispensedLitres(), "a shift that sold nothing");
    }

    @Test
    @DisplayName("correct: opening and/or closing replaced all-or-nothing, still counting up")
    void correct() {
        MeterReading reading = open("1000", "1000");
        reading.close(l("1500"), 9, AT);

        reading.correct(null, l("1450"));
        assertEquals(l("450.000"), reading.dispensedLitres());

        assertThrows(IllegalArgumentException.class, () -> reading.correct(l("1460"), null), "opening above the closing");
        assertEquals(l("1000.000"), reading.openingReading(), "nothing changed");
        assertThrows(IllegalArgumentException.class, () -> reading.correct(l("999"), null), "opening below the previous reading");

        reading.correct(l("1010"), l("1460"));
        assertEquals(l("10.000"), reading.openingGapLitres());
        assertEquals(l("450.000"), reading.dispensedLitres());
    }

    @Test
    @DisplayName("an open reading has no closing value to correct; its opening may be corrected")
    void correctOpen() {
        MeterReading reading = open("1000", "1000");

        assertThrows(IllegalStateException.class, () -> reading.correct(null, l("1100")));
        reading.correct(l("1000.5"), null);
        assertEquals(l("1000.500"), reading.openingReading());
    }

    @Test
    @DisplayName("restoring a closed reading keeps its closing fields; the copy constructor copies all")
    void restoreAndCopy() {
        MeterReading stored = MeterReadingRestorer.restore(4, 1, 2, DAY, l("100"), l("100"), l("180"), 9, AT, 10L, AT, AT, AT);
        MeterReading copy = new MeterReading(stored);

        assertEquals(l("80.000"), copy.dispensedLitres());
        assertEquals(10L, copy.closedBy());
        assertEquals(2, copy.shiftId());
        assertEquals(MeterReadingStatus.OPEN,
                MeterReadingRestorer.restore(5, 1, 2, DAY, l("100"), l("100"), null, 9, AT, null, null, AT, AT).status());
    }
}
