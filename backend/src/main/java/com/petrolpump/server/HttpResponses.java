package com.petrolpump.server;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.util.JsonWriter;
import com.petrolpump.validation.FieldError;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Writes an {@link ServerResponse} to the exchange using the envelopes defined in
 * docs/API_DOCUMENTATION.md. The only place in the code base that writes response bodies.
 *
 * <p>Body bytes are produced <em>before</em> {@code sendResponseHeaders} so the exact
 * {@code Content-Length} is known; the JDK server then sends a fixed-length response
 * instead of chunked encoding.
 */
public final class HttpResponses {

    private HttpResponses() {
        throw new AssertionError("Utility class");
    }

    public static void send(HttpExchange exchange, ServerResponse response) throws IOException {
        response.headers().forEach((name, value) -> exchange.getResponseHeaders().set(name, value));

        // Exhaustive switch over the sealed ResponseBody: no default branch needed, and a new
        // body type would not compile until it is handled here.
        String json = switch (response.body()) {
            case ServerResponse.SuccessBody(String message, String data) -> JsonWriter.object()
                    .bool("success", true)
                    .string("message", message)
                    .raw("data", data)
                    .string("timestamp", timestamp())
                    .build();
            case ServerResponse.ErrorBody(String code, String message, String requestId, List<FieldError> fieldErrors) ->
                    JsonWriter.object()
                            .bool("success", false)
                            .string("message", message)
                            .raw("error", errorJson(exchange, response.status(), code, requestId, fieldErrors))
                            .string("timestamp", timestamp())
                            .build();
            case ServerResponse.EmptyBody() -> null;
        };

        if (json == null) {
            exchange.sendResponseHeaders(response.status(), -1);
            return;
        }
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", AppConstants.CONTENT_TYPE_JSON);
        // HEAD: same headers as GET, but the body must not be sent (RFC 9110 section 9.3.2).
        if ("HEAD".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(response.status(), -1);
            return;
        }
        exchange.sendResponseHeaders(response.status(), body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static String errorJson(HttpExchange exchange, int status, String code, String requestId,
                                    List<FieldError> fieldErrors) {
        JsonWriter error = JsonWriter.object()
                .string("code", code)
                .number("status", status)
                .string("path", exchange.getRequestURI().getPath());
        if (requestId != null) {
            error.string("requestId", requestId);
        }
        if (!fieldErrors.isEmpty()) {
            List<String> items = fieldErrors.stream()
                    .map(fieldError -> JsonWriter.object()
                            .string("field", fieldError.field())
                            .string("message", fieldError.message())
                            .string("rejectedValue", fieldError.rejectedValue() == null
                                    ? null : String.valueOf(fieldError.rejectedValue()))
                            .build())
                    .toList();
            error.raw("fieldErrors", JsonWriter.array(items));
        }
        return error.build();
    }

    static String timestamp() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
