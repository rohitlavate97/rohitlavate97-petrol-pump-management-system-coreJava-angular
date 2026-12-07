package com.petrolpump.server;

import com.petrolpump.validation.FieldError;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable description of a response, returned by every {@link RequestHandler}.
 *
 * <p>The body is a sealed hierarchy, so the writer's {@code switch} over it is checked for
 * exhaustiveness by the compiler:
 * <ul>
 *   <li>{@link SuccessBody} - success envelope with message and data</li>
 *   <li>{@link ErrorBody} - error envelope with code and message</li>
 *   <li>{@link EmptyBody} - no body (e.g. 204)</li>
 * </ul>
 *
 * @param status  HTTP status code
 * @param headers extra response headers (Content-Type is set by the writer)
 * @param body    what to put in the body
 */
public record ServerResponse(int status, Map<String, String> headers, ResponseBody body) {

    public sealed interface ResponseBody permits SuccessBody, ErrorBody, EmptyBody {
    }

    /** @param dataJson already-serialized JSON value, or {@code null} for JSON null */
    public record SuccessBody(String message, String dataJson) implements ResponseBody {
    }

    /**
     * @param requestId   correlation id shown to the user and found in the logs; may be null
     * @param fieldErrors per-field validation failures; empty for other errors
     */
    public record ErrorBody(String code, String message, String requestId, List<FieldError> fieldErrors)
            implements ResponseBody {

        public ErrorBody {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(message, "message");
            fieldErrors = List.copyOf(fieldErrors);
        }

        public ErrorBody(String code, String message) {
            this(code, message, null, List.of());
        }
    }

    public record EmptyBody() implements ResponseBody {
    }

    public ServerResponse {
        if (status < 100 || status > 599) {
            throw new IllegalArgumentException("Invalid HTTP status " + status);
        }
        headers = Map.copyOf(headers);
        Objects.requireNonNull(body, "body");
        if (status == 204 && !(body instanceof EmptyBody)) {
            throw new IllegalArgumentException("204 No Content must not have a body");
        }
    }

    public static ServerResponse ok(String message, String dataJson) {
        return new ServerResponse(200, Map.of(), new SuccessBody(message, dataJson));
    }

    public static ServerResponse created(String message, String dataJson, String location) {
        return new ServerResponse(201, Map.of("Location", location), new SuccessBody(message, dataJson));
    }

    public static ServerResponse noContent() {
        return new ServerResponse(204, Map.of(), new EmptyBody());
    }

    public static ServerResponse error(int status, String code, String message) {
        return new ServerResponse(status, Map.of(), new ErrorBody(code, message));
    }

    /** Returns a copy with the header added only if it is not already set. */
    public ServerResponse withHeaderIfAbsent(String name, String value) {
        return headers.containsKey(name) ? this : withHeader(name, value);
    }

    /** Returns a copy with one more header ("wither" style - the record stays immutable). */
    public ServerResponse withHeader(String name, String value) {
        Map<String, String> merged = new LinkedHashMap<>(headers);
        merged.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(value, "value"));
        return new ServerResponse(status, merged, body);
    }
}
