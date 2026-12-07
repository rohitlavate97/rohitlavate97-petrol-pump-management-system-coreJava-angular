package com.petrolpump.controller.tank;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.FuelTankResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.tank.FuelTankService;
import com.petrolpump.validation.tank.FuelTankValidators;

import java.util.Objects;

/** Fuel tank endpoints (Phase 10A); calibration and stock movements follow in 10B and 10C. */
public final class FuelTankController implements Controller {

    public static final String TANKS = AppConstants.API_BASE_PATH + "/fuel-tanks";
    public static final String TANK = TANKS + "/{id}";

    private final FuelTankService service;

    public FuelTankController(FuelTankService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(TANKS, Permission.TANK_READ, this::list);
        routes.post(TANKS, Permission.TANK_MANAGE, this::create);
        routes.get(TANK, Permission.TANK_READ, this::get);
        routes.put(TANK, Permission.TANK_MANAGE, this::update);
        routes.patch(TANK + "/status", Permission.TANK_MANAGE, this::changeStatus);
        routes.delete(TANK, Permission.TANK_MANAGE, this::delete);
    }

    /** {@code GET /fuel-tanks?status=ACTIVE&fuelCategoryId=3&q=T1&page=0&size=20&sort=tankNumber,asc}. */
    ServerResponse list(ServerRequest request) {
        return ServerResponse.ok("Fuel tanks", PageResponse.from(service.list(
                QueryParams.enumParam(request, "status", TankStatus.class),
                QueryParams.idParam(request, "fuelCategoryId"),
                QueryParams.termParam(request, "q"),
                request.pageRequest(JdbcFuelTankRepository.SORT_FIELDS))));
    }

    ServerResponse create(ServerRequest request) {
        FuelTankRequests.Create body = request.bodyAs(FuelTankRequests.Create.class, FuelTankValidators.CREATE);
        FuelTankResponse created = service.create(Controller.principalOf(request), body, Controller.metadataOf(request));
        return ServerResponse.created("Fuel tank created", created, TANKS + "/" + created.id());
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Fuel tank", service.get(request.pathParamAsId("id")));
    }

    ServerResponse update(ServerRequest request) {
        FuelTankRequests.Update body = request.bodyAs(FuelTankRequests.Update.class, FuelTankValidators.UPDATE);
        return ServerResponse.ok("Fuel tank updated", service.update(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    ServerResponse changeStatus(ServerRequest request) {
        FuelTankRequests.ChangeStatus body = request.bodyAs(FuelTankRequests.ChangeStatus.class, FuelTankValidators.CHANGE_STATUS);
        return ServerResponse.ok("Fuel tank status updated", service.changeStatus(Controller.principalOf(request),
                request.pathParamAsId("id"), TankStatus.valueOf(body.status()), Controller.metadataOf(request)));
    }

    ServerResponse delete(ServerRequest request) {
        service.delete(Controller.principalOf(request), request.pathParamAsId("id"), Controller.metadataOf(request));
        return ServerResponse.noContent();
    }
}
