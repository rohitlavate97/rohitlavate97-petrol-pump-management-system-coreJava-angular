package com.petrolpump.controller.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.dto.user.CurrentUserResponse;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.server.ExceptionMapper;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.RequestPath;
import com.petrolpump.server.Route;
import com.petrolpump.server.RouteMatch;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.auth.LoginService;
import com.petrolpump.service.auth.RegistrationService;
import com.petrolpump.service.user.UserProfileService;
import com.petrolpump.validation.auth.RegisterRequestValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthControllerTest {

    private static final String BODY = "{\"username\":\"asha.k\",\"email\":\"asha@example.in\","
            + "\"password\":\"tanker arrives every tuesday\",\"fullName\":\"Asha Kulkarni\",\"phone\":null}";
    private static final RegisterRequest REQUEST = new RegisterRequest("asha.k", "asha@example.in",
            "tanker arrives every tuesday", "Asha Kulkarni", null);

    private RegistrationService service;
    private AuthController controller;
    private UserProfileService profiles;

    @BeforeEach
    void setUp() {
        service = mock(RegistrationService.class);
        profiles = mock(UserProfileService.class);
        controller = new AuthController(service, RegisterRequestValidator.create(new PasswordPolicy()), mock(LoginService.class),
                profiles,
                new RefreshCookies(new RefreshTokenConfig(Duration.ofDays(7), false)));
    }

    private static ServerRequest post(String body) {
        ServerRequest request = new ServerRequest(new FakeHttpExchange("POST", AuthController.REGISTER, body)
                .withRequestHeader("Content-Type", "application/json"), 10_000);
        request.setAttribute(ExceptionMapper.REQUEST_ID, "req-9");
        return request;
    }

    @Test
    @DisplayName("valid request: 201, Location, public profile; service gets request metadata")
    void registers() {
        UserResponse created = new UserResponse(7, "asha.k", "asha@example.in", "Asha Kulkarni", null, "ACTIVE",
                List.of("CUSTOMER"), Instant.parse("2026-11-23T04:30:00Z"));
        RequestMetadata metadata = new RequestMetadata("req-9", "127.0.0.1");
        when(service.register(REQUEST, metadata)).thenReturn(created);

        ServerResponse response = controller.register(post(BODY));

        assertEquals(201, response.status());
        assertEquals("/api/v1/users/7", response.headers().get("Location"));
        assertSame(created, assertInstanceOf(ServerResponse.SuccessBody.class, response.body()).data());
        verify(service).register(REQUEST, metadata);
    }

    @Test
    @DisplayName("invalid request: 422 before the service is called")
    void invalid() {
        assertThrows(ValidationException.class, () -> controller.register(post("{\"username\":\"x\"}")));

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("GET /auth/me returns the profile of the authenticated principal, not cacheable")
    void me() {
        AuthenticatedUser principal = new AuthenticatedUser(7, "asha.k", Set.of(RoleCode.CUSTOMER));
        UserResponse profile = new UserResponse(7, "asha.k", "asha@example.in", "Asha Kulkarni", null, "ACTIVE",
                List.of("CUSTOMER"), Instant.parse("2026-11-23T04:30:00Z"));
        CurrentUserResponse current = new CurrentUserResponse(profile, List.of());
        when(profiles.currentUser(principal)).thenReturn(current);
        ServerRequest request = new ServerRequest(new FakeHttpExchange("GET", AuthController.ME), 1024);
        request.setAttribute(AuthenticationMiddleware.PRINCIPAL, principal);

        ServerResponse response = controller.me(request);

        assertEquals(200, response.status());
        assertSame(current, assertInstanceOf(ServerResponse.SuccessBody.class, response.body()).data());
        assertEquals("no-store", response.headers().get("Cache-Control"));
    }

    @Test
    @DisplayName("register and login are public; /auth/me requires authentication")
    void routeAccess() {
        Router.Builder builder = Router.builder();
        controller.registerRoutes(builder);
        Router router = builder.build();

        assertTrue(route(router, HttpMethod.POST, AuthController.REGISTER).isPublic());
        assertTrue(route(router, HttpMethod.POST, AuthController.LOGIN).isPublic());
        assertFalse(route(router, HttpMethod.GET, AuthController.ME).isPublic());
    }

    private static Route route(Router router, HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route();
    }
}
