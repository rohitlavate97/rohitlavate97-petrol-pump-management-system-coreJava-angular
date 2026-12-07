package com.petrolpump.exception;

import com.petrolpump.validation.FieldError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiExceptionHierarchyTest {

    private static void assertMapping(ApiException e, int status, String code) {
        assertEquals(status, e.status(), e.getClass().getSimpleName() + " status");
        assertEquals(code, e.errorCode(), e.getClass().getSimpleName() + " code");
    }

    @Test
    @DisplayName("each exception carries the documented status and error code")
    void statusAndCodes() {
        assertMapping(new ResourceNotFoundException("Fuel category", 7), 404, "RESOURCE_NOT_FOUND");
        assertMapping(new RouteNotFoundException("GET", "/x"), 404, "ROUTE_NOT_FOUND");
        assertMapping(new MethodNotAllowedException("PUT", "/x", "GET"), 405, "METHOD_NOT_ALLOWED");
        assertMapping(new DuplicateResourceException("Supplier", "gstin", "27AAA"), 409, "DUPLICATE_RESOURCE");
        assertMapping(new BusinessRuleException("INSUFFICIENT_STOCK", "Not enough diesel"), 409, "INSUFFICIENT_STOCK");
        assertMapping(new UnauthenticatedException("Missing token"), 401, "UNAUTHENTICATED");
        assertMapping(new TokenExpiredException(), 401, "TOKEN_EXPIRED");
        assertMapping(new AccessDeniedException("Admins only"), 403, "ACCESS_DENIED");
        assertMapping(new NotImplementedException("TRACE"), 501, "NOT_IMPLEMENTED");
        assertMapping(new UnsupportedMediaTypeException("use JSON"), 415, "UNSUPPORTED_MEDIA_TYPE");
        assertMapping(new ValidationException(List.of(new FieldError("name", "must not be blank", ""))), 422, "VALIDATION_FAILED");
    }

    @Test
    @DisplayName("messages are built from their parts")
    void messages() {
        assertEquals("Fuel category with id 7 was not found", new ResourceNotFoundException("Fuel category", 7).getMessage());
        assertEquals("Supplier with gstin '27AAA' already exists",
                new DuplicateResourceException("Supplier", "gstin", "27AAA").getMessage());
    }

    @Test
    @DisplayName("TokenExpiredException is an UnauthenticatedException")
    void tokenExpiredIsUnauthenticated() {
        assertTrue(new TokenExpiredException() instanceof UnauthenticatedException);
    }

    @Test
    @DisplayName("ValidationException keeps an immutable copy of its field errors and needs at least one")
    void validationErrors() {
        List<FieldError> errors = new ArrayList<>(List.of(new FieldError("price", "must be greater than 0", -5)));
        ValidationException e = new ValidationException(errors);
        errors.clear();

        assertEquals(1, e.fieldErrors().size());
        assertThrows(UnsupportedOperationException.class, () -> e.fieldErrors().clear());
        assertThrows(IllegalArgumentException.class, () -> new ValidationException(List.of()));
    }

    @Test
    @DisplayName("MethodNotAllowedException carries the Allow header value")
    void allowHeader() {
        assertEquals("GET, HEAD", new MethodNotAllowedException("PUT", "/x", "GET, HEAD").allowHeader());
    }
}
