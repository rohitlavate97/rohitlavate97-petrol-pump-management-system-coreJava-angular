package com.petrolpump.controller.reading;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.controller.nozzle.NozzleController;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.repository.reading.MeterReadingRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.reading.MeterReadingService;
import com.petrolpump.validation.reading.MeterReadingValidators;

import java.util.Objects;

/** Shifts and nozzle meter readings (Phase 11C). */
public final class MeterReadingController implements Controller {

    public static final String SHIFTS = AppConstants.API_BASE_PATH + "/shifts";
    public static final String NOZZLE_READINGS = NozzleController.NOZZLE + "/meter-readings";
    public static final String READINGS = AppConstants.API_BASE_PATH + "/meter-readings";
    /** A literal segment: matched before {@code /meter-readings/{id}}. */
    public static final String DISCREPANCIES = READINGS + "/discrepancies";
    public static final String READING = READINGS + "/{id}";

    private final MeterReadingService service;

    public MeterReadingController(MeterReadingService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(SHIFTS, Permission.METER_READING_READ, this::shifts);
        routes.post(NOZZLE_READINGS, Permission.METER_READING_RECORD, this::open);
        routes.get(NOZZLE_READINGS, Permission.METER_READING_READ, this::forNozzle);
        routes.get(READINGS, Permission.METER_READING_READ, this::search);
        routes.get(DISCREPANCIES, Permission.METER_READING_REVIEW, this::discrepancies);
        routes.get(READING, Permission.METER_READING_READ, this::get);
        routes.post(READING + "/close", Permission.METER_READING_RECORD, this::close);
        routes.patch(READING, Permission.METER_READING_REVIEW, this::correct);
    }

    ServerResponse shifts(ServerRequest request) {
        return ServerResponse.ok("Shifts", service.shifts());
    }

    /** {@code POST /nozzles/{id}/meter-readings} with {@code {"shiftId":1,"readingDate":"2026-12-04","openingReading":125430.5}}. */
    ServerResponse open(ServerRequest request) {
        MeterReadingRequests.Open body = request.bodyAs(MeterReadingRequests.Open.class, MeterReadingValidators.OPEN);
        MeterReadingResponse opened = service.open(Controller.principalOf(request), request.pathParamAsId("id"), body,
                Controller.metadataOf(request));
        return ServerResponse.created("Meter reading opened", opened, READINGS + "/" + opened.id());
    }

    ServerResponse forNozzle(ServerRequest request) {
        return ServerResponse.ok("Meter readings", PageResponse.from(service.forNozzle(request.pathParamAsId("id"),
                QueryParams.dateParam(request, "from"), QueryParams.dateParam(request, "to"),
                request.pageRequest(MeterReadingRepository.SORT_FIELDS))));
    }

    /** {@code GET /meter-readings?nozzleId=&shiftId=&from=&to=&status=OPEN}: business days, both inclusive. */
    ServerResponse search(ServerRequest request) {
        return ServerResponse.ok("Meter readings", PageResponse.from(service.search(
                QueryParams.idParam(request, "nozzleId"), QueryParams.idParam(request, "shiftId"),
                QueryParams.dateParam(request, "from"), QueryParams.dateParam(request, "to"),
                QueryParams.enumParam(request, "status", MeterReadingStatus.class),
                request.pageRequest(MeterReadingRepository.SORT_FIELDS))));
    }

    ServerResponse discrepancies(ServerRequest request) {
        return ServerResponse.ok("Meter reading discrepancies", PageResponse.from(service.discrepancies(
                QueryParams.dateParam(request, "from"), QueryParams.dateParam(request, "to"),
                request.pageRequest(MeterReadingRepository.SORT_FIELDS))));
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Meter reading", service.get(request.pathParamAsId("id")));
    }

    ServerResponse close(ServerRequest request) {
        MeterReadingRequests.Close body = request.bodyAs(MeterReadingRequests.Close.class, MeterReadingValidators.CLOSE);
        return ServerResponse.ok("Meter reading closed", service.close(Controller.principalOf(request), request.pathParamAsId("id"),
                body, Controller.metadataOf(request)));
    }

    ServerResponse correct(ServerRequest request) {
        MeterReadingRequests.Correct body = request.bodyAs(MeterReadingRequests.Correct.class, MeterReadingValidators.CORRECT);
        return ServerResponse.ok("Meter reading corrected", service.correct(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }
}
