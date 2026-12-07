package com.petrolpump.controller.tank;

import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.tank.CalibrationRequests;
import com.petrolpump.enums.Permission;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.tank.TankCalibrationService;
import com.petrolpump.validation.tank.CalibrationValidators;

import java.util.Objects;

/** Calibration charts of fuel tanks (Phase 10B). */
public final class TankCalibrationController implements Controller {

    public static final String CALIBRATION = FuelTankController.TANK + "/calibration";
    public static final String VOLUME = CALIBRATION + "/volume";

    private final TankCalibrationService service;

    public TankCalibrationController(TankCalibrationService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(CALIBRATION, Permission.TANK_READ, this::chart);
        routes.put(CALIBRATION, Permission.TANK_CALIBRATE, this::replace);
        routes.get(VOLUME, Permission.TANK_READ, this::volume);
    }

    ServerResponse chart(ServerRequest request) {
        return ServerResponse.ok("Calibration chart", service.chart(request.pathParamAsId("id")));
    }

    /** {@code PUT}: the body is the complete chart; repeating the call changes nothing. */
    ServerResponse replace(ServerRequest request) {
        CalibrationRequests.Replace body = request.bodyAs(CalibrationRequests.Replace.class, CalibrationValidators.REPLACE);
        return ServerResponse.ok("Calibration chart replaced", service.replace(Controller.principalOf(request),
                request.pathParamAsId("id"), body, Controller.metadataOf(request)));
    }

    /** {@code GET /fuel-tanks/{id}/calibration/volume?dipMm=1234.5}. */
    ServerResponse volume(ServerRequest request) {
        return ServerResponse.ok("Volume at dip", service.volumeAt(request.pathParamAsId("id"),
                QueryParams.requiredDecimalParam(request, "dipMm")));
    }
}
