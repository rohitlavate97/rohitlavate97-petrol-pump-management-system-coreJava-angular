package com.petrolpump.server;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.util.JsonWriter;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Writes JSON responses using the envelopes defined in docs/API_DOCUMENTATION.md.
 *
 * <p>Body bytes are produced <em>before</em> {@code sendResponseHeaders} so the exact
 * {@code Content-Length} is known; the JDK server then sends a fixed-length response
 * instead of chunked encoding.
 */
public final class HttpResponses {

    private HttpResponses() {
        throw new AssertionError("Utility class");
    }

    public static void sendSuccess(HttpExchange exchange, int status, String message, String dataJson)
            throws IOException {
        String body = JsonWriter.object()
                .bool("success", true)
                .string("message", message)
                .raw("data", dataJson)
                .string("timestamp", timestamp())
                .build();
        sendJson(exchange, status, body);
    }

    public static void sendError(HttpExchange exchange, int status, String code, String message)
            throws IOException {
        String error = JsonWriter.object()
                .string("code", code)
                .number("status", status)
                .string("path", exchange.getRequestURI().getPath())
                .build();
        String body = JsonWriter.object()
                .bool("success", false)
                .string("message", message)
                .raw("error", error)
                .string("timestamp", timestamp())
                .build();
        sendJson(exchange, status, body);
    }

    public static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", AppConstants.CONTENT_TYPE_JSON);

        // HEAD responses and 204 must not carry a body; -1 tells HttpServer "no body".
        if ("HEAD".equals(exchange.getRequestMethod()) || status == 204) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    static String timestamp() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
