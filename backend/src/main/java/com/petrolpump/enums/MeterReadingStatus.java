package com.petrolpump.enums;

/** Whether a shift's meter reading still waits for its closing value; derived from {@code closing_reading}. */
public enum MeterReadingStatus {
    /** Opened at the start of the shift. */
    OPEN,
    /** Closed at the end of the shift: the dispensed quantity is known. */
    CLOSED
}
