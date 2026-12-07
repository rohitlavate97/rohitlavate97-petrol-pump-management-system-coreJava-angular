package com.petrolpump.controller.purchasing;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.dto.purchasing.FuelPurchaseResponse;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.repository.purchasing.FuelPurchaseRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.purchasing.FuelPurchaseService;
import com.petrolpump.validation.purchasing.FuelPurchaseValidators;

import java.util.Objects;

/** Fuel delivery receipt and supplier payment endpoints (Phase 12B). */
public final class FuelPurchaseController implements Controller {

    public static final String PURCHASES = AppConstants.API_BASE_PATH + "/fuel-purchases";
    public static final String PURCHASE = PURCHASES + "/{id}";

    private final FuelPurchaseService service;
    private final FuelPurchaseValidators validators;

    public FuelPurchaseController(FuelPurchaseService service, FuelPurchaseValidators validators) {
        this.service = Objects.requireNonNull(service, "service");
        this.validators = Objects.requireNonNull(validators, "validators");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(PURCHASES, Permission.PURCHASE_READ, this::search);
        routes.post(PURCHASES, Permission.PURCHASE_RECEIVE, this::receive);
        routes.get(PURCHASE, Permission.PURCHASE_READ, this::get);
        routes.patch(PURCHASE + "/payment-status", Permission.PURCHASE_PAYMENT_MANAGE, this::updatePaymentStatus);
    }

    /**
     * {@code GET /fuel-purchases?supplierId=&purchaseOrderId=&fuelCategoryId=&tankId=&paymentStatus=&from=&to=&q=}:
     * invoice dates inclusive.
     */
    ServerResponse search(ServerRequest request) {
        return ServerResponse.ok("Fuel purchases", PageResponse.from(service.search(
                QueryParams.idParam(request, "supplierId"),
                QueryParams.idParam(request, "purchaseOrderId"),
                QueryParams.idParam(request, "fuelCategoryId"),
                QueryParams.idParam(request, "tankId"),
                QueryParams.enumParam(request, "paymentStatus", PaymentStatus.class),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to"),
                QueryParams.termParam(request, "q"),
                request.pageRequest(FuelPurchaseRepository.SORT_FIELDS))));
    }

    ServerResponse receive(ServerRequest request) {
        FuelPurchaseRequests.Receive body = request.bodyAs(FuelPurchaseRequests.Receive.class, validators.receive());
        FuelPurchaseResponse created = service.receive(Controller.principalOf(request), body, Controller.metadataOf(request));
        return ServerResponse.created("Fuel purchase received", created, PURCHASES + "/" + created.id());
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Fuel purchase", service.get(request.pathParamAsId("id")));
    }

    ServerResponse updatePaymentStatus(ServerRequest request) {
        FuelPurchaseRequests.UpdatePaymentStatus body = request.bodyAs(
                FuelPurchaseRequests.UpdatePaymentStatus.class, FuelPurchaseValidators.UPDATE_PAYMENT);
        return ServerResponse.ok("Fuel purchase payment status updated", service.updatePaymentStatus(
                Controller.principalOf(request), request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }
}
