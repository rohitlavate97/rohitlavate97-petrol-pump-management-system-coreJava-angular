package com.petrolpump.controller.purchasing;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.repository.purchasing.PurchaseOrderRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.purchasing.PurchaseOrderService;
import com.petrolpump.validation.purchasing.PurchaseOrderValidators;

import java.util.Objects;

/** Fuel purchase order endpoints (Phase 12A). */
public final class PurchaseOrderController implements Controller {

    public static final String ORDERS = AppConstants.API_BASE_PATH + "/purchase-orders";
    public static final String ORDER = ORDERS + "/{id}";

    private final PurchaseOrderService service;
    private final PurchaseOrderValidators validators;

    public PurchaseOrderController(PurchaseOrderService service, PurchaseOrderValidators validators) {
        this.service = Objects.requireNonNull(service, "service");
        this.validators = Objects.requireNonNull(validators, "validators");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(ORDERS, Permission.PURCHASE_READ, this::search);
        routes.post(ORDERS, Permission.PURCHASE_ORDER_MANAGE, this::create);
        routes.get(ORDER, Permission.PURCHASE_READ, this::get);
        routes.put(ORDER, Permission.PURCHASE_ORDER_MANAGE, this::update);
        routes.patch(ORDER + "/status", Permission.PURCHASE_ORDER_MANAGE, this::changeStatus);
    }

    /** {@code GET /purchase-orders?supplierId=&status=&from=&to=&q=}: order dates inclusive. */
    ServerResponse search(ServerRequest request) {
        return ServerResponse.ok("Purchase orders", PageResponse.from(service.search(
                QueryParams.idParam(request, "supplierId"),
                QueryParams.enumParam(request, "status", PurchaseOrderStatus.class),
                QueryParams.dateParam(request, "from"),
                QueryParams.dateParam(request, "to"),
                QueryParams.termParam(request, "q"),
                request.pageRequest(PurchaseOrderRepository.SORT_FIELDS))));
    }

    ServerResponse create(ServerRequest request) {
        PurchaseOrderRequests.Create body = request.bodyAs(PurchaseOrderRequests.Create.class, validators.create());
        PurchaseOrderResponse created = service.create(Controller.principalOf(request), body, Controller.metadataOf(request));
        return ServerResponse.created("Purchase order created", created, ORDERS + "/" + created.id());
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Purchase order", service.get(request.pathParamAsId("id")));
    }

    ServerResponse update(ServerRequest request) {
        PurchaseOrderRequests.Update body = request.bodyAs(PurchaseOrderRequests.Update.class, validators.update());
        return ServerResponse.ok("Purchase order updated", service.update(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    ServerResponse changeStatus(ServerRequest request) {
        PurchaseOrderRequests.ChangeStatus body = request.bodyAs(PurchaseOrderRequests.ChangeStatus.class,
                PurchaseOrderValidators.CHANGE_STATUS);
        return ServerResponse.ok("Purchase order status updated", service.changeStatus(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }
}
