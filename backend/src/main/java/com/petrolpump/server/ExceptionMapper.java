package com.petrolpump.server;

import com.petrolpump.exception.ApiException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.MethodNotAllowedException;
import com.petrolpump.exception.TransientDataAccessException;
import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.validation.FieldError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/**
 * The single place that turns an exception into an HTTP error response
 * (the role of Spring's {@code @ControllerAdvice}).
 *
 * <ul>
 *   <li>{@link ApiException} subclasses map to their own status and code, with extra headers
 *       where HTTP requires them ({@code Allow} for 405, {@code WWW-Authenticate} for 401).</li>
 *   <li>Anything else is a bug or an infrastructure failure: logged with its stack trace and
 *       answered with a generic 500, so internal details never leak to the client.</li>
 * </ul>
 * Logging follows the status: 4xx are expected client errors (no stack trace), 5xx are ours.
 */
public final class ExceptionMapper {

    private static final Logger log = LoggerFactory.getLogger(ExceptionMapper.class);

    /** Attribute under which the request id is stored (set by the request-context filter). */
    public static final AttributeKey<String> REQUEST_ID = AttributeKey.of("requestId", String.class);

    public ServerResponse toResponse(Throwable failure, ServerRequest request) {
        String requestId = request.attribute(REQUEST_ID).orElse(null);

        // Type patterns are tested top to bottom: subclasses must come before ApiException,
        // otherwise the compiler reports the later case as dominated (unreachable).
        return switch (failure) {
            case ValidationException e -> {
                logClientError(e, request);
                yield error(e, requestId, e.fieldErrors());
            }
            case MethodNotAllowedException e -> {
                logClientError(e, request);
                yield error(e, requestId, List.of()).withHeader("Allow", e.allowHeader());
            }
            case UnauthenticatedException e -> {
                logClientError(e, request);
                yield error(e, requestId, List.of()).withHeader("WWW-Authenticate", "Bearer");
            }
            case ApiException e when e.status() >= 500 -> {
                log.error("{} {} failed with {}: {}", request.rawMethod(), request.rawPath(), e.status(), e.getMessage(), e);
                yield error(e, requestId, List.of());
            }
            case ApiException e -> {
                logClientError(e, request);
                yield error(e, requestId, List.of());
            }
            case DataIntegrityViolationException e when e.kind() != DataIntegrityViolationException.Kind.NOT_NULL -> {
                // Expected under concurrency (two users creating the same code) or when deleting a
                // referenced record; messages stay generic - table and constraint names are internal.
                log.info("{} {} rejected by database constraint {} ({})", request.rawMethod(), request.rawPath(),
                        e.constraint(), e.kind());
                yield switch (e.kind()) {
                    case UNIQUE -> dbError(409, "DUPLICATE_RESOURCE", "A record with the same unique value already exists", requestId);
                    case FOREIGN_KEY -> dbError(409, "RESOURCE_IN_USE",
                            "The operation conflicts with related records", requestId);
                    case CHECK, EXCLUSION -> dbError(409, "CONSTRAINT_VIOLATION",
                            "The operation conflicts with the current data", requestId);
                    case NOT_NULL -> throw new IllegalStateException("excluded by the guard above");
                };
            }
            case TransientDataAccessException e -> {
                log.warn("{} {} hit a transient database failure: {}", request.rawMethod(), request.rawPath(), e.getMessage());
                yield dbError(503, "SERVICE_UNAVAILABLE", "Temporary database problem; please retry", requestId)
                        .withHeader("Retry-After", "1");
            }
            default -> {
                // Includes NOT_NULL violations and other DataAccessExceptions: bugs, not client errors.
                log.error("Unhandled error processing {} {}", request.rawMethod(), request.rawPath(), failure);
                yield new ServerResponse(500, Map.of(), new ServerResponse.ErrorBody(
                        "INTERNAL_ERROR", "An unexpected error occurred", requestId, List.of()));
            }
        };
    }

    private static ServerResponse error(ApiException e, String requestId, List<FieldError> fieldErrors) {
        return new ServerResponse(e.status(), Map.of(),
                new ServerResponse.ErrorBody(e.errorCode(), e.getMessage(), requestId, fieldErrors));
    }

    private static ServerResponse dbError(int status, String code, String message, String requestId) {
        return new ServerResponse(status, Map.of(), new ServerResponse.ErrorBody(code, message, requestId, List.of()));
    }

    private static void logClientError(ApiException e, ServerRequest request) {
        log.debug("{} {} rejected with {} {}: {}", request.rawMethod(), request.rawPath(), e.status(), e.errorCode(), e.getMessage());
    }
}
