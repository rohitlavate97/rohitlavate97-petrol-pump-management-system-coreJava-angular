package com.petrolpump.controller.dispenser;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.dispenser.DispenserResponse;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.repository.dispenser.JdbcDispenserRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.dispenser.DispenserService;
import com.petrolpump.validation.dispenser.DispenserValidators;

import java.util.Objects;

/** Dispenser endpoints (Phase 11A); nozzles follow in 11B. */
public final class DispenserController implements Controller {

    public static final String DISPENSERS = AppConstants.API_BASE_PATH + "/dispensers";
    public static final String DISPENSER = DISPENSERS + "/{id}";

    private final DispenserService service;
    private final DispenserValidators validators;

    public DispenserController(DispenserService service, DispenserValidators validators) {
        this.service = Objects.requireNonNull(service, "service");
        this.validators = Objects.requireNonNull(validators, "validators");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(DISPENSERS, Permission.DISPENSER_READ, this::list);
        routes.post(DISPENSERS, Permission.DISPENSER_MANAGE, this::create);
        routes.get(DISPENSER, Permission.DISPENSER_READ, this::get);
        routes.put(DISPENSER, Permission.DISPENSER_MANAGE, this::update);
        routes.patch(DISPENSER + "/status", Permission.DISPENSER_STATUS, this::changeStatus);
        routes.delete(DISPENSER, Permission.DISPENSER_MANAGE, this::delete);
    }

    /** {@code GET /dispensers?status=ACTIVE&q=island&page=0&size=20&sort=code,asc}. */
    ServerResponse list(ServerRequest request) {
        return ServerResponse.ok("Dispensers", PageResponse.from(service.list(
                QueryParams.enumParam(request, "status", DispenserStatus.class),
                QueryParams.termParam(request, "q"),
                request.pageRequest(JdbcDispenserRepository.SORT_FIELDS))));
    }

    ServerResponse create(ServerRequest request) {
        DispenserRequests.Create body = request.bodyAs(DispenserRequests.Create.class, validators.create());
        DispenserResponse created = service.create(Controller.principalOf(request), body, Controller.metadataOf(request));
        return ServerResponse.created("Dispenser created", created, DISPENSERS + "/" + created.id());
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Dispenser", service.get(request.pathParamAsId("id")));
    }

    ServerResponse update(ServerRequest request) {
        DispenserRequests.Update body = request.bodyAs(DispenserRequests.Update.class, validators.update());
        return ServerResponse.ok("Dispenser updated", service.update(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    ServerResponse changeStatus(ServerRequest request) {
        DispenserRequests.ChangeStatus body = request.bodyAs(DispenserRequests.ChangeStatus.class, DispenserValidators.CHANGE_STATUS);
        return ServerResponse.ok("Dispenser status updated", service.changeStatus(Controller.principalOf(request),
                request.pathParamAsId("id"), DispenserStatus.valueOf(body.status()), Controller.metadataOf(request)));
    }

    ServerResponse delete(ServerRequest request) {
        service.delete(Controller.principalOf(request), request.pathParamAsId("id"), Controller.metadataOf(request));
        return ServerResponse.noContent();
    }
}
