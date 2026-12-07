package com.petrolpump.controller.auth;

import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.server.ExceptionMapper;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.auth.LoginService;
import com.petrolpump.service.auth.RegistrationService;
import com.petrolpump.validation.auth.RegisterRequestValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @BeforeEach
    void setUp() {
        service = mock(RegistrationService.class);
        controller = new AuthController(service, RegisterRequestValidator.create(new PasswordPolicy()), mock(LoginService.class));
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
}
