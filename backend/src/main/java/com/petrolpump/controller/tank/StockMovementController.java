package com.petrolpump.controller.tank;

import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.tank.StockMovementService;

import java.util.Objects;

/** Stock movements of fuel tanks (Phase 10C). */
public final class StockMovementController implements Controller {

    public static final String MOVEMENTS = FuelTankController.TANK + "/stock-movements";
    public static final String MOVEMENT = MOVEMENTS + "/{movementId}";

    private final StockMovementService service;

    public StockMovementController(StockMovementService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(MOVEMENTS, Permission.TANK_READ, this::movements);
        routes.get(MOVEMENT, Permission.TANK_READ, this::movement);
    }

    /**
     * {@code GET /fuel-tanks/{id}/stock-movements?from=2026-11-01&to=2026-11-30&type=ADJUSTMENT_LOSS&page=0&size=20}:
     * days in the business time zone, both inclusive; newest first unless {@code sort=createdAt,asc}.
     */
    ServerResponse movements(ServerRequest request) {
        return ServerResponse.ok("Stock movements", PageResponse.from(service.movements(
                request.pathParamAsId("id"),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to"),
                QueryParams.enumParam(request, "type", StockMovementType.class),
                request.pageRequest(StockLedgerRepository.SORT_FIELDS))));
    }

    ServerResponse movement(ServerRequest request) {
        return ServerResponse.ok("Stock movement", service.movement(request.pathParamAsId("id"),
                request.pathParamAsId("movementId")));
    }
}
