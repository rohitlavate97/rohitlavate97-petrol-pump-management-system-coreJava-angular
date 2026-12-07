package com.petrolpump.controller.nozzle;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.controller.dispenser.DispenserController;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.nozzle.NozzleResponse;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.repository.nozzle.FuelNozzleRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.nozzle.NozzleService;
import com.petrolpump.validation.nozzle.NozzleValidators;

import java.util.Objects;

/** Nozzle endpoints (Phase 11B): fitted under a dispenser, managed on their own. Dispenser permissions apply. */
public final class NozzleController implements Controller {

    public static final String DISPENSER_NOZZLES = DispenserController.DISPENSER + "/nozzles";
    public static final String NOZZLES = AppConstants.API_BASE_PATH + "/nozzles";
    public static final String NOZZLE = NOZZLES + "/{id}";

    private final NozzleService service;

    public NozzleController(NozzleService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(DISPENSER_NOZZLES, Permission.DISPENSER_READ, this::listForDispenser);
        routes.post(DISPENSER_NOZZLES, Permission.DISPENSER_MANAGE, this::create);
        routes.get(NOZZLES, Permission.DISPENSER_READ, this::search);
        routes.get(NOZZLE, Permission.DISPENSER_READ, this::get);
        routes.put(NOZZLE, Permission.DISPENSER_MANAGE, this::update);
        routes.patch(NOZZLE + "/status", Permission.DISPENSER_STATUS, this::changeStatus);
        routes.delete(NOZZLE, Permission.DISPENSER_MANAGE, this::delete);
    }

    /** {@code GET /dispensers/{id}/nozzles}: all of them, by number (a dispenser has a handful). */
    ServerResponse listForDispenser(ServerRequest request) {
        return ServerResponse.ok("Nozzles", service.listForDispenser(request.pathParamAsId("id")));
    }

    ServerResponse create(ServerRequest request) {
        NozzleRequests.Create body = request.bodyAs(NozzleRequests.Create.class, NozzleValidators.CREATE);
        NozzleResponse created = service.create(Controller.principalOf(request), request.pathParamAsId("id"), body,
                Controller.metadataOf(request));
        return ServerResponse.created("Nozzle fitted", created, NOZZLES + "/" + created.id());
    }

    /** {@code GET /nozzles?dispenserId=1&tankId=2&status=ACTIVE&page=0&size=20}. */
    ServerResponse search(ServerRequest request) {
        return ServerResponse.ok("Nozzles", PageResponse.from(service.search(
                QueryParams.idParam(request, "dispenserId"),
                QueryParams.idParam(request, "tankId"),
                QueryParams.enumParam(request, "status", NozzleStatus.class),
                request.pageRequest(FuelNozzleRepository.SORT_FIELDS))));
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Nozzle", service.get(request.pathParamAsId("id")));
    }

    ServerResponse update(ServerRequest request) {
        NozzleRequests.Update body = request.bodyAs(NozzleRequests.Update.class, NozzleValidators.UPDATE);
        return ServerResponse.ok("Nozzle updated", service.update(Controller.principalOf(request), request.pathParamAsId("id"),
                body, Controller.metadataOf(request)));
    }

    ServerResponse changeStatus(ServerRequest request) {
        NozzleRequests.ChangeStatus body = request.bodyAs(NozzleRequests.ChangeStatus.class, NozzleValidators.CHANGE_STATUS);
        return ServerResponse.ok("Nozzle status updated", service.changeStatus(Controller.principalOf(request),
                request.pathParamAsId("id"), NozzleStatus.valueOf(body.status()), Controller.metadataOf(request)));
    }

    ServerResponse delete(ServerRequest request) {
        service.delete(Controller.principalOf(request), request.pathParamAsId("id"), Controller.metadataOf(request));
        return ServerResponse.noContent();
    }
}
