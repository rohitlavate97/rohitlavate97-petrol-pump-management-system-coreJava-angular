package com.petrolpump.controller;

import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.RequestPath;
import com.petrolpump.server.RouteMatch;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ControllerTest {

    private final Controller tanks = routes -> routes
            .get("/api/v1/fuel-tanks", request -> ServerResponse.ok("tanks", List.of()))
            .get("/api/v1/fuel-tanks/{id}", request -> ServerResponse.ok("tank", request.pathParamAsId("id")));

    private final Controller suppliers = routes -> routes
            .get("/api/v1/suppliers", request -> ServerResponse.ok("suppliers", List.of()));

    private static Router routerOf(List<Controller> controllers) {
        Router.Builder builder = Router.builder();
        controllers.forEach(controller -> controller.registerRoutes(builder));
        return builder.build();
    }

    @Test
    @DisplayName("several controllers contribute routes to one router")
    void contributeRoutes() {
        Router router = routerOf(List.of(tanks, suppliers));

        assertEquals(3, router.routes().size());
        assertInstanceOf(RouteMatch.Found.class, router.resolve(HttpMethod.GET, RequestPath.segments("/api/v1/suppliers")));
        assertInstanceOf(RouteMatch.Found.class, router.resolve(HttpMethod.GET, RequestPath.segments("/api/v1/fuel-tanks/4")));
    }

    @Test
    @DisplayName("two controllers claiming the same route fail at startup")
    void conflictingControllers() {
        Controller duplicate = routes -> routes.get("/api/v1/fuel-tanks/{tankId}", request -> ServerResponse.noContent());

        assertThrows(IllegalStateException.class, () -> routerOf(List.of(tanks, duplicate)));
    }
}
