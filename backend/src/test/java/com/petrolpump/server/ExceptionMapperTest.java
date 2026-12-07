package com.petrolpump.server;

import com.petrolpump.exception.AccessDeniedException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.MethodNotAllowedException;
import com.petrolpump.exception.NotImplementedException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.TokenExpiredException;
import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.util.JsonCodec;
import com.petrolpump.validation.FieldError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExceptionMapperTest {

    private final ExceptionMapper mapper = new ExceptionMapper();

    private static ServerRequest request(String method, String uri) {
        return new ServerRequest(new FakeHttpExchange(method, uri), 1024);
    }

    private static ServerResponse.ErrorBody body(ServerResponse response) {
        return assertInstanceOf(ServerResponse.ErrorBody.class, response.body());
    }

    @Test
    @DisplayName("ApiException maps to its own status and code")
    void apiExceptions() {
        ServerRequest request = request("GET", "/x");

        assertEquals(404, mapper.toResponse(new ResourceNotFoundException("Tank", 9), request).status());
        assertEquals(403, mapper.toResponse(new AccessDeniedException("no"), request).status());
        ServerResponse conflict = mapper.toResponse(new BusinessRuleException("INSUFFICIENT_STOCK", "Only 20 L left"), request);
        assertEquals(409, conflict.status());
        assertEquals("INSUFFICIENT_STOCK", body(conflict).code());
        assertEquals("Only 20 L left", body(conflict).message());
    }

    @Test
    @DisplayName("405 carries Allow; 401 carries WWW-Authenticate, also for expired tokens")
    void requiredHeaders() {
        ServerRequest request = request("PUT", "/x");

        assertEquals("GET, HEAD", mapper.toResponse(new MethodNotAllowedException("PUT", "/x", "GET, HEAD"), request)
                .headers().get("Allow"));
        assertEquals("Bearer", mapper.toResponse(new UnauthenticatedException("no token"), request)
                .headers().get("WWW-Authenticate"));
        ServerResponse expired = mapper.toResponse(new TokenExpiredException(), request);
        assertEquals("Bearer", expired.headers().get("WWW-Authenticate"));
        assertEquals("TOKEN_EXPIRED", body(expired).code());
    }

    @Test
    @DisplayName("validation errors carry their field errors")
    void validation() {
        ServerResponse response = mapper.toResponse(new ValidationException(List.of(
                new FieldError("name", "must not be blank", ""),
                new FieldError("pricePerLitre", "must be greater than 0", -5))), request("POST", "/x"));

        assertEquals(422, response.status());
        assertEquals(2, body(response).fieldErrors().size());
        assertEquals("pricePerLitre", body(response).fieldErrors().get(1).field());
    }

    @Test
    @DisplayName("unknown exceptions become a generic 500 that leaks nothing")
    void unexpected() {
        ServerResponse response = mapper.toResponse(new IOException("connection to db-prod-7 refused"), request("GET", "/x"));

        assertEquals(500, response.status());
        assertEquals("INTERNAL_ERROR", body(response).code());
        assertFalse(body(response).message().contains("db-prod-7"));
    }

    @Test
    @DisplayName("5xx ApiExceptions keep their status")
    void serverSideApiException() {
        assertEquals(501, mapper.toResponse(new NotImplementedException("TRACE"), request("TRACE", "/x")).status());
    }

    @Test
    @DisplayName("request id is copied into the error body when present")
    void requestId() {
        ServerRequest withId = request("GET", "/x");
        withId.setAttribute(ExceptionMapper.REQUEST_ID, "req-123");

        assertEquals("req-123", body(mapper.toResponse(new AccessDeniedException("no"), withId)).requestId());
        assertNull(body(mapper.toResponse(new AccessDeniedException("no"), request("GET", "/x"))).requestId());
    }

    @Test
    @DisplayName("the writer renders requestId and fieldErrors in the error envelope")
    void writerOutput() throws IOException {
        ServerRequest request = request("POST", "/api/v1/fuel-categories");
        request.setAttribute(ExceptionMapper.REQUEST_ID, "req-9");
        ServerResponse response = mapper.toResponse(new ValidationException(List.of(
                new FieldError("code", "must match ^[A-Z0-9_]{2,20}$", "pe trol"))), request);
        FakeHttpExchange exchange = new FakeHttpExchange("POST", "/api/v1/fuel-categories");

        new ResponseWriter(JsonCodec.defaultCodec(), Clock.systemUTC()).write(exchange, response);

        String json = exchange.responseBodyAsString();
        assertEquals(422, exchange.getResponseCode());
        assertTrue(json.contains("\"requestId\":\"req-9\""));
        assertTrue(json.contains("\"fieldErrors\":[{\"field\":\"code\",\"message\":\"must match ^[A-Z0-9_]{2,20}$\",\"rejectedValue\":\"pe trol\"}]"));
    }
}
