package com.petrolpump.controller.user;

import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.user.UserSearchCriteria;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.RequestPath;
import com.petrolpump.server.RouteMatch;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.user.UserAdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The controller inside a pipeline; a small middleware stands in for an authenticated admin. */
class UserAdminControllerTest {

    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(1, "admin", Set.of(RoleCode.ADMIN));
    private static final UserResponse RAVI = new UserResponse(4, "ravi", "ravi@example.in", "Ravi", null, "ACTIVE",
            List.of("EMPLOYEE"), Instant.parse("2026-11-01T00:00:00Z"));

    private UserAdminService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(UserAdminService.class);
        Router.Builder builder = Router.builder();
        new UserAdminController(service).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router)
                .routeMiddleware((request, next) -> {
                    request.setAttribute(AuthenticationMiddleware.PRINCIPAL, ADMIN);
                    return next.proceed(request);
                })
                .build();
    }

    private ServerResponse call(String method, String path, String body) {
        FakeHttpExchange exchange = body == null ? new FakeHttpExchange(method, path)
                : new FakeHttpExchange(method, path, body).withRequestHeader("Content-Type", "application/json");
        return pipeline.handle(new ServerRequest(exchange, 10_000));
    }

    private static String errorCode(ServerResponse response) {
        return assertInstanceOf(ServerResponse.ErrorBody.class, response.body()).code();
    }

    private Permission permission(HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route().permission();
    }

    @Test
    @DisplayName("every route declares the permission it needs")
    void permissions() {
        assertEquals(Permission.USER_READ, permission(HttpMethod.GET, "/api/v1/users"));
        assertEquals(Permission.USER_READ, permission(HttpMethod.GET, "/api/v1/users/4"));
        assertEquals(Permission.USER_MANAGE, permission(HttpMethod.PUT, "/api/v1/users/4/roles"));
        assertEquals(Permission.USER_MANAGE, permission(HttpMethod.PATCH, "/api/v1/users/4/status"));
    }

    @Test
    @DisplayName("list parses filters case-insensitively and returns a page")
    void list() {
        PageRequest pageRequest = new PageRequest(0, 20, Sort.by(Sort.Order.asc("username")));
        UserSearchCriteria criteria = new UserSearchCriteria(RoleCode.EMPLOYEE, UserStatus.ACTIVE, "rav");
        when(service.list(criteria, pageRequest)).thenReturn(new Page<>(List.of(RAVI), pageRequest, 1));

        ServerResponse response = call("GET", "/api/v1/users?role=employee&status=Active&q=Rav", null);

        assertEquals(200, response.status());
        PageResponse<?> page = assertInstanceOf(PageResponse.class,
                assertInstanceOf(ServerResponse.SuccessBody.class, response.body()).data());
        assertEquals(1L, page.totalItems());
    }

    @Test
    @DisplayName("unknown filter values and over-long search terms are 400s")
    void badFilters() {
        ServerResponse badRole = call("GET", "/api/v1/users?role=pilot", null);

        assertEquals(400, badRole.status());
        assertEquals("Query parameter 'role' must be one of [SUPER_ADMIN, ADMIN, MANAGER, EMPLOYEE, CUSTOMER]",
                assertInstanceOf(ServerResponse.ErrorBody.class, badRole.body()).message());
        assertEquals(400, call("GET", "/api/v1/users?q=" + "x".repeat(101), null).status());
    }

    @Test
    @DisplayName("change roles passes the parsed set, the actor and the target id")
    void changeRoles() {
        RequestMetadata metadata = new RequestMetadata(null, "127.0.0.1", null);
        when(service.changeRoles(ADMIN, 4, EnumSet.of(RoleCode.EMPLOYEE, RoleCode.MANAGER), metadata)).thenReturn(RAVI);

        ServerResponse response = call("PUT", "/api/v1/users/4/roles", "{\"roles\":[\"MANAGER\",\"EMPLOYEE\"]}");

        assertEquals(200, response.status());
        verify(service).changeRoles(ADMIN, 4, EnumSet.of(RoleCode.EMPLOYEE, RoleCode.MANAGER), metadata);
    }

    @Test
    @DisplayName("invalid role or status bodies are 422 before the service runs")
    void validation() {
        for (String body : new String[] {"{\"roles\":[]}", "{\"roles\":[\"PILOT\"]}", "{\"roles\":[\"EMPLOYEE\",\"EMPLOYEE\"]}"}) {
            ServerResponse response = call("PUT", "/api/v1/users/4/roles", body);
            assertEquals(422, response.status(), body);
            assertEquals("VALIDATION_FAILED", errorCode(response));
        }
        assertEquals(422, call("PATCH", "/api/v1/users/4/status", "{\"status\":\"BANNED\"}").status());
        verifyNoInteractions(service);
    }
}
