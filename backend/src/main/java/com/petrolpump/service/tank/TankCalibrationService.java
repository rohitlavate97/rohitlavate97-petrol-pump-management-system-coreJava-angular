package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.CalibrationRequests;
import com.petrolpump.dto.tank.CalibrationResponses;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.math.BigDecimal;

/** Dip-to-volume charts and conversions. */
public interface TankCalibrationService {

    /** @throws com.petrolpump.exception.ResourceNotFoundException (404) for an unknown tank */
    CalibrationResponses.Chart chart(long tankId);

    /**
     * Replaces the whole chart atomically.
     *
     * @throws com.petrolpump.exception.ValidationException (422) for a chart that breaks the rules
     */
    CalibrationResponses.Chart replace(AuthenticatedUser actor, long tankId, CalibrationRequests.Replace request,
                                       RequestMetadata metadata);

    /**
     * @throws com.petrolpump.exception.BusinessRuleException (409 CALIBRATION_MISSING) without a chart
     * @throws com.petrolpump.exception.ValidationException   (422) for a dip outside the chart
     */
    CalibrationResponses.Volume volumeAt(long tankId, BigDecimal dipMm);
}
