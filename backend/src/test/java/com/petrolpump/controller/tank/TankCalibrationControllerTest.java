package com.petrolpump.controller.tank;

import com.petrolpump.dto.tank.CalibrationResponses;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.RequestPath;
import com.petrolpump.server.RouteMatch;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.tank.TankCalibrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TankCalibrationControllerTest {

    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "manager", Set.of(RoleCode.MANAGER));

    private TankCalibrationService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(TankCalibrationService.class);
        Router.Builder builder = Router.builder();
        new TankCalibrationController(service).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router).routeMiddleware((request, next) -> {
            request.setAttribute(AuthenticationMiddleware.PRINCIPAL, MANAGER);
            return next.proceed(request);
        }).build();
    }

    private ServerResponse call(String method, String path, String body) {
        FakeHttpExchange exchange = body == null ? new FakeHttpExchange(method, path)
                : new FakeHttpExchange(method, path, body).withRequestHeader("Content-Type", "application/json");
        return pipeline.handle(new ServerRequest(exchange, 100_000));
    }

    private Permission permission(HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route().permission();
    }

    @Test
    @DisplayName("reading needs TANK_READ; replacing needs TANK_CALIBRATE")
    void permissions() {
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/4/calibration"));
        assertEquals(Permission.TANK_CALIBRATE, permission(HttpMethod.PUT, "/api/v1/fuel-tanks/4/calibration"));
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/4/calibration/volume"));
    }

    @Test
    @DisplayName("volume: the dip is parsed exactly; missing or malformed is 400")
    void volume() {
        when(service.volumeAt(4, new BigDecimal("1500.5"))).thenReturn(
                new CalibrationResponses.Volume(4, new BigDecimal("1500.5"), new BigDecimal("14505.500"), true));

        assertEquals(200, call("GET", "/api/v1/fuel-tanks/4/calibration/volume?dipMm=1500.5", null).status());
        assertEquals(400, call("GET", "/api/v1/fuel-tanks/4/calibration/volume", null).status());
        assertEquals(400, call("GET", "/api/v1/fuel-tanks/4/calibration/volume?dipMm=abc", null).status());
    }

    @Test
    @DisplayName("per-point errors name the point: points[1].dipMm")
    void pointErrors() {
        ServerResponse response = call("PUT", "/api/v1/fuel-tanks/4/calibration",
                "{\"points\":[{\"dipMm\":0,\"volumeLitres\":0},{\"dipMm\":10.25,\"volumeLitres\":5}]}");

        assertEquals(422, response.status());
        ServerResponse.ErrorBody error = assertInstanceOf(ServerResponse.ErrorBody.class, response.body());
        assertTrue(error.fieldErrors().stream().anyMatch(e -> e.field().equals("points[1].dipMm")), error.fieldErrors().toString());
        verifyNoInteractions(service);
    }
}
