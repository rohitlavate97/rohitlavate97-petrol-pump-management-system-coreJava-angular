package com.petrolpump.controller.purchasing;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.dto.purchasing.SupplierResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.repository.purchasing.SupplierRepository;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.purchasing.SupplierService;
import com.petrolpump.validation.purchasing.SupplierValidators;

import java.util.Objects;

/** Fuel supplier endpoints (Phase 12A). */
public final class SupplierController implements Controller {

    public static final String SUPPLIERS = AppConstants.API_BASE_PATH + "/suppliers";
    public static final String SUPPLIER = SUPPLIERS + "/{id}";

    private final SupplierService service;

    public SupplierController(SupplierService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(SUPPLIERS, Permission.SUPPLIER_READ, this::list);
        routes.post(SUPPLIERS, Permission.SUPPLIER_MANAGE, this::create);
        routes.get(SUPPLIER, Permission.SUPPLIER_READ, this::get);
        routes.put(SUPPLIER, Permission.SUPPLIER_MANAGE, this::update);
        routes.patch(SUPPLIER + "/status", Permission.SUPPLIER_MANAGE, this::changeStatus);
        routes.delete(SUPPLIER, Permission.SUPPLIER_MANAGE, this::delete);
    }

    /** {@code GET /suppliers?status=ACTIVE&q=iocl&page=0&size=20&sort=code,asc}. */
    ServerResponse list(ServerRequest request) {
        return ServerResponse.ok("Suppliers", PageResponse.from(service.list(
                QueryParams.enumParam(request, "status", SupplierStatus.class),
                QueryParams.termParam(request, "q"),
                request.pageRequest(SupplierRepository.SORT_FIELDS))));
    }

    ServerResponse create(ServerRequest request) {
        SupplierRequests.Create body = request.bodyAs(SupplierRequests.Create.class, SupplierValidators.CREATE);
        SupplierResponse created = service.create(Controller.principalOf(request), body, Controller.metadataOf(request));
        return ServerResponse.created("Supplier registered", created, SUPPLIERS + "/" + created.id());
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("Supplier", service.get(request.pathParamAsId("id")));
    }

    ServerResponse update(ServerRequest request) {
        SupplierRequests.Update body = request.bodyAs(SupplierRequests.Update.class, SupplierValidators.UPDATE);
        return ServerResponse.ok("Supplier updated", service.update(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    ServerResponse changeStatus(ServerRequest request) {
        SupplierRequests.ChangeStatus body = request.bodyAs(SupplierRequests.ChangeStatus.class, SupplierValidators.CHANGE_STATUS);
        return ServerResponse.ok("Supplier status updated", service.changeStatus(Controller.principalOf(request),
                request.pathParamAsId("id"), SupplierStatus.valueOf(body.status()), Controller.metadataOf(request)));
    }

    ServerResponse delete(ServerRequest request) {
        service.delete(Controller.principalOf(request), request.pathParamAsId("id"), Controller.metadataOf(request));
        return ServerResponse.noContent();
    }
}
