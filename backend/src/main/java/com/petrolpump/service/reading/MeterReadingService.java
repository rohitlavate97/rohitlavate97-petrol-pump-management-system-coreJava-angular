package com.petrolpump.service.reading;

import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.dto.reading.ShiftResponse;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.time.LocalDate;
import java.util.List;

/** Shift meter readings of nozzles: open, close, correct, list and the gap report. */
public interface MeterReadingService {

    List<ShiftResponse> shifts();

    /**
     * Opens a nozzle's reading for a shift; moves the nozzle's totalizer to the opening value.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException  (404) unknown nozzle
     * @throws com.petrolpump.exception.ValidationException        (422) unknown shift
     * @throws com.petrolpump.exception.BusinessRuleException      (409) SHIFT_NOT_STARTED, NOZZLE_NOT_IN_SERVICE,
     *                                                             READING_ALREADY_OPEN, METER_BEHIND
     * @throws com.petrolpump.exception.DuplicateResourceException (409) the shift already has a reading for the nozzle
     */
    MeterReadingResponse open(AuthenticatedUser actor, long nozzleId, MeterReadingRequests.Open request, RequestMetadata metadata);

    /**
     * Closes a reading; moves the nozzle's totalizer to the closing value.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) READING_CLOSED, CLOSING_BELOW_OPENING
     */
    MeterReadingResponse close(AuthenticatedUser actor, long readingId, MeterReadingRequests.Close request, RequestMetadata metadata);

    /**
     * A manager's correction of the nozzle's latest reading, audited with the reason.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) READING_NOT_LATEST, READING_NOT_CLOSED,
     *                                                        METER_BEHIND, CLOSING_BELOW_OPENING
     */
    MeterReadingResponse correct(AuthenticatedUser actor, long readingId, MeterReadingRequests.Correct request,
                                 RequestMetadata metadata);

    MeterReadingResponse get(long readingId);

    /** All filters optional; {@code from}/{@code to} are business days, both inclusive. */
    Page<MeterReadingResponse> search(Long nozzleId, Long shiftId, LocalDate from, LocalDate to, MeterReadingStatus status,
                                      PageRequest request);

    /** A nozzle's readings. @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown nozzle */
    Page<MeterReadingResponse> forNozzle(long nozzleId, LocalDate from, LocalDate to, PageRequest request);

    /** Readings whose opening didn't continue from the previous reading; recorded-sales mismatches join in Phase 13A. */
    Page<MeterReadingResponse> discrepancies(LocalDate from, LocalDate to, PageRequest request);
}
