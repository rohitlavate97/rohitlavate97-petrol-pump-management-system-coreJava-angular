package com.petrolpump.controller.maintenance;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.controller.nozzle.NozzleController;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceResponse;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.enums.Permission;
import com.petrolpump.repository.maintenance.NozzleMaintenanceRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.maintenance.NozzleMaintenanceService;
import com.petrolpump.validation.maintenance.NozzleMaintenanceValidators;

import java.util.Objects;

/** Nozzle maintenance logs and cost/duration summaries (Phase 11D). */
public final class NozzleMaintenanceController implements Controller {

    public static final String NOZZLE_MAINTENANCE = NozzleController.NOZZLE + "/maintenance";
    public static final String NOZZLE_MAINTENANCE_SUMMARY = NOZZLE_MAINTENANCE + "/summary";
    public static final String MAINTENANCE = AppConstants.API_BASE_PATH + "/nozzle-maintenance";
    /** Literal segment: matched before {@code /nozzle-maintenance/{id}}. */
    public static final String MAINTENANCE_SUMMARY = MAINTENANCE + "/summary";
    public static final String MAINTENANCE_RECORD = MAINTENANCE + "/{id}";

    private final NozzleMaintenanceService service;
    private final NozzleMaintenanceValidators validators;

    public NozzleMaintenanceController(NozzleMaintenanceService service, NozzleMaintenanceValidators validators) {
        this.service = Objects.requireNonNull(service, "service");
        this.validators = Objects.requireNonNull(validators, "validators");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.post(NOZZLE_MAINTENANCE, Permission.DISPENSER_STATUS, this::start);
        routes.get(NOZZLE_MAINTENANCE, Permission.DISPENSER_READ, this::forNozzle);
        routes.get(NOZZLE_MAINTENANCE_SUMMARY, Permission.DISPENSER_READ, this::summarizeNozzle);
        routes.get(MAINTENANCE, Permission.DISPENSER_READ, this::search);
        routes.get(MAINTENANCE_SUMMARY, Permission.DISPENSER_READ, this::summarizeAcrossNozzles);
        routes.get(MAINTENANCE_RECORD, Permission.DISPENSER_READ, this::get);
        routes.post(MAINTENANCE_RECORD + "/complete", Permission.DISPENSER_STATUS, this::complete);
        routes.post(MAINTENANCE_RECORD + "/cancel", Permission.DISPENSER_STATUS, this::cancel);
    }

    ServerResponse start(ServerRequest request) {
        NozzleMaintenanceRequests.Start body = request.bodyAs(NozzleMaintenanceRequests.Start.class, validators.start());
        NozzleMaintenanceResponse started = service.start(Controller.principalOf(request), request.pathParamAsId("id"), body,
                Controller.metadataOf(request));
        return ServerResponse.created("Nozzle maintenance started", started, MAINTENANCE + "/" + started.id());
    }

    /** {@code GET /nozzles/{id}/maintenance?from=&to=&type=&status=}: days inclusive in the business time zone. */
    ServerResponse forNozzle(ServerRequest request) {
        return ServerResponse.ok("Nozzle maintenance logs", PageResponse.from(service.forNozzle(
                request.pathParamAsId("id"),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to"),
                QueryParams.enumParam(request, "type", MaintenanceType.class),
                QueryParams.enumParam(request, "status", MaintenanceStatus.class),
                request.pageRequest(NozzleMaintenanceRepository.SORT_FIELDS))));
    }

    ServerResponse summarizeNozzle(ServerRequest request) {
        return ServerResponse.ok("Nozzle maintenance summary", service.summarizeNozzle(
                request.pathParamAsId("id"),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to")));
    }

    /** {@code GET /nozzle-maintenance?nozzleId=&dispenserId=&from=&to=&type=&status=}. */
    ServerResponse search(ServerRequest request) {
        return ServerResponse.ok("Nozzle maintenance logs", PageResponse.from(service.search(
                QueryParams.idParam(request, "nozzleId"),
                QueryParams.idParam(request, "dispenserId"),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to"),
                QueryParams.enumParam(request, "type", MaintenanceType.class),
                QueryParams.enumParam(request, "status", MaintenanceStatus.class),
                request.pageRequest(NozzleMaintenanceRepository.SORT_FIELDS))));
    }

    ServerResponse summarizeAcrossNozzles(ServerRequest request) {
        return ServerResponse.ok("Nozzle maintenance summary", service.summarizeAcrossNozzles(
                QueryParams.idParam(request, "dispenserId"),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to")));
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Nozzle maintenance log", service.get(request.pathParamAsId("id")));
    }

    ServerResponse complete(ServerRequest request) {
        NozzleMaintenanceRequests.Complete body = request.bodyAs(NozzleMaintenanceRequests.Complete.class, validators.complete());
        return ServerResponse.ok("Nozzle maintenance completed", service.complete(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    ServerResponse cancel(ServerRequest request) {
        NozzleMaintenanceRequests.Cancel body = request.bodyAs(NozzleMaintenanceRequests.Cancel.class,
                NozzleMaintenanceValidators.CANCEL);
        return ServerResponse.ok("Nozzle maintenance cancelled", service.cancel(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }
}
