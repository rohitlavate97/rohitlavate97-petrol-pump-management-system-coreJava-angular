package com.petrolpump.controller.tank;

import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.tank.StockMovementService;
import com.petrolpump.validation.tank.StockMovementValidators;

import java.util.Objects;

/** Stock movements of fuel tanks (Phase 10C). */
public final class StockMovementController implements Controller {

    public static final String MOVEMENTS = FuelTankController.TANK + "/stock-movements";
    public static final String MOVEMENT = MOVEMENTS + "/{movementId}";
    public static final String ADJUSTMENTS = FuelTankController.TANK + "/stock-adjustments";
    /** A literal segment: the router prefers it over {@code /fuel-tanks/{id}}. */
    public static final String LOW_STOCK = FuelTankController.TANKS + "/low-stock";
    public static final int DEFAULT_LOW_STOCK_LIMIT = 20;
    public static final int MAX_LOW_STOCK_LIMIT = 100;

    private final StockMovementService service;

    public StockMovementController(StockMovementService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(MOVEMENTS, Permission.TANK_READ, this::movements);
        routes.get(MOVEMENT, Permission.TANK_READ, this::movement);
        routes.post(ADJUSTMENTS, Permission.STOCK_ADJUST, this::adjust);
        routes.get(LOW_STOCK, Permission.TANK_READ, this::lowStock);
    }

    /** {@code GET /fuel-tanks/low-stock?limit=5}: the most urgent active tanks below their threshold. */
    ServerResponse lowStock(ServerRequest request) {
        return ServerResponse.ok("Low-stock tanks", service.lowStock(
                QueryParams.intParam(request, "limit", DEFAULT_LOW_STOCK_LIMIT, 1, MAX_LOW_STOCK_LIMIT)));
    }

    /**
     * {@code POST /fuel-tanks/{id}/stock-adjustments} with {@code {"direction":"LOSS","quantityLitres":12.5,"reason":"..."}}:
     * 201 with the ledger row and the tank afterwards; Location points at the new ledger row.
     */
    ServerResponse adjust(ServerRequest request) {
        long tankId = request.pathParamAsId("id");
        StockMovementRequests.Adjust body = request.bodyAs(StockMovementRequests.Adjust.class, StockMovementValidators.ADJUST);
        StockAdjustmentResponse adjusted = service.adjust(Controller.principalOf(request), tankId, body, Controller.metadataOf(request));
        return ServerResponse.created("Stock adjusted", adjusted,
                FuelTankController.TANKS + "/" + tankId + "/stock-movements/" + adjusted.movement().id());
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
