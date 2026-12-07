package com.petrolpump.controller.sale;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.repository.sale.SaleRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.sale.SaleService;
import com.petrolpump.validation.sale.SaleValidators;

import java.util.Objects;

/** Fuel sales, split payments, POS receipts, cancellations and daily summary endpoints (Phases 13A-13C). */
public final class SaleController implements Controller {

    public static final String SALES = AppConstants.API_BASE_PATH + "/sales";
    /** Literal segment registered alongside {@code /sales/{id}}. */
    public static final String DAILY_SUMMARY = SALES + "/daily-summary";
    public static final String SALE = SALES + "/{id}";

    private final SaleService service;
    private final SaleValidators validators;

    public SaleController(SaleService service, SaleValidators validators) {
        this.service = Objects.requireNonNull(service, "service");
        this.validators = Objects.requireNonNull(validators, "validators");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.post(SALES, Permission.SALE_RECORD, this::record);
        routes.get(SALES, Permission.SALE_READ, this::search);
        routes.get(DAILY_SUMMARY, Permission.SALE_READ_ALL, this::dailySummary);
        routes.get(SALE, Permission.SALE_READ, this::get);
        routes.get(SALE + "/receipt", Permission.SALE_READ, this::receipt);
        routes.post(SALE + "/cancel", Permission.SALE_CANCEL, this::cancel);
    }

    ServerResponse record(ServerRequest request) {
        String idempotencyKey = request.header("Idempotency-Key").orElse(null);
        SaleRequests.Create body = request.bodyAs(SaleRequests.Create.class, validators.create());
        SaleService.RecordOutcome outcome = service.record(
                Controller.principalOf(request), idempotencyKey, body, Controller.metadataOf(request));
        String location = SALES + "/" + outcome.sale().id();
        if (outcome.replayed()) {
            return ServerResponse.ok("Sale already recorded", outcome.sale()).withHeader("Location", location);
        }
        return ServerResponse.created("Sale recorded", outcome.sale(), location);
    }

    /**
     * {@code GET /sales?customerId=&shiftId=&fuelCategoryId=&status=&from=&to=&q=}:
     * {@code from}/{@code to} filter {@code businessDate} inclusively. Attendants without
     * {@code SALE_READ_ALL} only see their own sales.
     */
    ServerResponse search(ServerRequest request) {
        return ServerResponse.ok("Sales", PageResponse.from(service.search(
                Controller.principalOf(request),
                QueryParams.idParam(request, "customerId"),
                QueryParams.idParam(request, "shiftId"),
                QueryParams.idParam(request, "fuelCategoryId"),
                QueryParams.enumParam(request, "status", SaleStatus.class),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to"),
                QueryParams.termParam(request, "q"),
                request.pageRequest(SaleRepository.SORT_FIELDS))));
    }

    ServerResponse dailySummary(ServerRequest request) {
        return ServerResponse.ok("Daily sales summary",
                service.dailySummary(QueryParams.dateParam(request, "date")));
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Sale",
                service.get(Controller.principalOf(request), request.pathParamAsId("id")));
    }

    ServerResponse receipt(ServerRequest request) {
        return ServerResponse.ok("Sale receipt",
                service.receipt(Controller.principalOf(request), request.pathParamAsId("id")));
    }

    ServerResponse cancel(ServerRequest request) {
        SaleRequests.Cancel body = request.bodyAs(SaleRequests.Cancel.class, SaleValidators.CANCEL);
        return ServerResponse.ok("Sale cancelled", service.cancel(
                Controller.principalOf(request), request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }
}
