package com.petrolpump.controller.fuel;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.dto.fuel.FuelCategoryResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.repository.fuel.FuelPriceHistoryRepository;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.fuel.FuelCategoryService;
import com.petrolpump.validation.fuel.FuelCategoryValidators;

import java.util.Locale;
import java.util.Objects;

/** Fuel category endpoints; each route requires the permission listed in the API catalogue. */
public final class FuelCategoryController implements Controller {

    public static final String CATEGORIES = AppConstants.API_BASE_PATH + "/fuel-categories";
    public static final String CATEGORY = CATEGORIES + "/{id}";

    private final FuelCategoryService service;

    public FuelCategoryController(FuelCategoryService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(CATEGORIES, Permission.FUEL_READ, this::list);
        routes.post(CATEGORIES, Permission.FUEL_MANAGE, this::create);
        routes.get(CATEGORY, Permission.FUEL_READ, this::get);
        routes.put(CATEGORY, Permission.FUEL_MANAGE, this::update);
        routes.patch(CATEGORY + "/status", Permission.FUEL_MANAGE, this::changeStatus);
        routes.patch(CATEGORY + "/price", Permission.FUEL_MANAGE, this::changePrice);
        routes.get(CATEGORY + "/price-history", Permission.FUEL_PRICE_HISTORY_READ, this::priceHistory);
        routes.delete(CATEGORY, Permission.FUEL_MANAGE, this::delete);
    }

    /** {@code GET /fuel-categories?active=true&q=pet&page=0&size=20&sort=name,asc}. */
    ServerResponse list(ServerRequest request) {
        Boolean active = request.queryParams().first("active").map(FuelCategoryController::parseBoolean).orElse(null);
        String term = request.queryParams().first("q").orElse(null);
        if (term != null && term.length() > 100) {
            throw new BadRequestException("Query parameter 'q' must be at most 100 characters");
        }
        return ServerResponse.ok("Fuel categories",
                PageResponse.from(service.list(active, term, request.pageRequest(JdbcFuelCategoryRepository.SORT_FIELDS))));
    }

    ServerResponse create(ServerRequest request) {
        FuelCategoryRequests.Create body = request.bodyAs(FuelCategoryRequests.Create.class, FuelCategoryValidators.CREATE);
        FuelCategoryResponse created = service.create(Controller.principalOf(request), body, Controller.metadataOf(request));
        return ServerResponse.created("Fuel category created", created, CATEGORIES + "/" + created.id());
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Fuel category", service.get(request.pathParamAsId("id")));
    }

    ServerResponse update(ServerRequest request) {
        FuelCategoryRequests.Update body = request.bodyAs(FuelCategoryRequests.Update.class, FuelCategoryValidators.UPDATE);
        return ServerResponse.ok("Fuel category updated", service.update(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    ServerResponse changeStatus(ServerRequest request) {
        FuelCategoryRequests.ChangeStatus body =
                request.bodyAs(FuelCategoryRequests.ChangeStatus.class, FuelCategoryValidators.CHANGE_STATUS);
        return ServerResponse.ok("Fuel category status updated", service.changeStatus(Controller.principalOf(request),
                request.pathParamAsId("id"), body.active(), Controller.metadataOf(request)));
    }

    ServerResponse changePrice(ServerRequest request) {
        FuelCategoryRequests.ChangePrice body =
                request.bodyAs(FuelCategoryRequests.ChangePrice.class, FuelCategoryValidators.CHANGE_PRICE);
        return ServerResponse.ok("Fuel price updated", service.changePrice(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    ServerResponse priceHistory(ServerRequest request) {
        return ServerResponse.ok("Price history", PageResponse.from(service.priceHistory(request.pathParamAsId("id"),
                request.pageRequest(FuelPriceHistoryRepository.SORT_FIELDS))));
    }

    ServerResponse delete(ServerRequest request) {
        service.delete(Controller.principalOf(request), request.pathParamAsId("id"), Controller.metadataOf(request));
        return ServerResponse.noContent();
    }

    /** Only "true" or "false" (any case): {@code ?active=yes} is a client mistake, not "no filter". */
    static Boolean parseBoolean(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> throw new BadRequestException("Query parameter 'active' must be true or false");
        };
    }
}
