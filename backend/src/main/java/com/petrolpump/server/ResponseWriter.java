package com.petrolpump.server;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.dto.ApiResponse;
import com.petrolpump.dto.ErrorResponse;
import com.petrolpump.util.JsonCodec;
import com.petrolpump.util.JsonCodecException;
import com.petrolpump.validation.FieldError;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/**
 * Writes a {@link ServerResponse} to the exchange: the only place that produces response
 * bodies. Envelopes are the {@link ApiResponse} / {@link ErrorResponse} records, serialized
 * by the shared {@link JsonCodec}.
 *
 * <p>The body is serialized <em>before</em> {@code sendResponseHeaders}: the exact
 * {@code Content-Length} is known, and if serialization fails the status can still be
 * changed to a 500.
 */
public final class ResponseWriter {

    private static final Logger log = LoggerFactory.getLogger(ResponseWriter.class);

    /** Used only if even the error envelope cannot be serialized. */
    private static final byte[] LAST_RESORT_BODY = ("{\"success\":false,\"message\":\"An unexpected error occurred\","
            + "\"error\":{\"code\":\"INTERNAL_ERROR\",\"status\":500}}").getBytes(StandardCharsets.UTF_8);

    private final JsonCodec jsonCodec;
    private final Clock clock;

    public ResponseWriter(JsonCodec jsonCodec, Clock clock) {
        this.jsonCodec = Objects.requireNonNull(jsonCodec, "jsonCodec");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void write(HttpExchange exchange, ServerResponse response) throws IOException {
        int status = response.status();
        byte[] body;
        try {
            body = serialize(exchange, response);
        } catch (JsonCodecException e) {
            // A handler returned data Jackson cannot serialize: a bug, reported as a 500.
            log.error("Could not serialize response body for {} {}", exchange.getRequestMethod(),
                    exchange.getRequestURI().getRawPath(), e);
            status = 500;
            body = internalErrorBody(exchange);
        }

        response.headers().forEach((name, value) -> exchange.getResponseHeaders().set(name, value));
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", AppConstants.CONTENT_TYPE_JSON);
        // HEAD: same status and headers as GET, but no body (RFC 9110 section 9.3.2).
        if ("HEAD".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    /** @return JSON bytes, or {@code null} when the response has no body */
    private byte[] serialize(HttpExchange exchange, ServerResponse response) {
        return switch (response.body()) {
            case ServerResponse.SuccessBody(String message, Object data) ->
                    jsonCodec.writeBytes(ApiResponse.of(message, data, now()));
            case ServerResponse.ErrorBody(String code, String message, String requestId, List<FieldError> fieldErrors) ->
                    jsonCodec.writeBytes(ErrorResponse.of(message, new ErrorResponse.ErrorDetails(
                            code, response.status(), exchange.getRequestURI().getPath(), requestId, fieldErrors), now()));
            case ServerResponse.EmptyBody() -> null;
        };
    }

    private byte[] internalErrorBody(HttpExchange exchange) {
        try {
            return jsonCodec.writeBytes(ErrorResponse.of("An unexpected error occurred", new ErrorResponse.ErrorDetails(
                    "INTERNAL_ERROR", 500, exchange.getRequestURI().getPath(), null, List.of()), now()));
        } catch (JsonCodecException e) {
            return LAST_RESORT_BODY.clone();
        }
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }
}
