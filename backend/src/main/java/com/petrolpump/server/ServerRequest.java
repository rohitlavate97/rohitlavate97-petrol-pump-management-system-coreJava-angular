package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.PayloadTooLargeException;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Read-only view of an incoming request, as seen by a {@link RequestHandler}.
 *
 * <p>Handlers work with this class instead of {@link HttpExchange}: they cannot write to
 * the connection directly, so status, headers and body always flow through one place
 * ({@link ServerResponse}) and the envelope format stays consistent.
 *
 * <p>One instance per request, used by one thread: not thread-safe and not meant to be.
 *
 * <p>Named {@code ServerRequest} rather than {@code HttpRequest} to avoid clashing with
 * {@code java.net.http.HttpRequest}, which tests import alongside it.
 */
public final class ServerRequest {

    private final HttpExchange exchange;
    private final HttpMethod method;
    private final Map<String, String> pathParams;
    private final QueryParameters queryParams;
    private final int maxBodyBytes;
    private byte[] body;   // read lazily, at most once

    public ServerRequest(HttpExchange exchange, HttpMethod method, Map<String, String> pathParams, int maxBodyBytes) {
        this.exchange = Objects.requireNonNull(exchange, "exchange");
        this.method = Objects.requireNonNull(method, "method");
        this.pathParams = Map.copyOf(pathParams);
        this.queryParams = QueryParameters.parse(exchange.getRequestURI().getRawQuery());
        this.maxBodyBytes = maxBodyBytes;
    }

    public HttpMethod method() {
        return method;
    }

    /** The decoded request path, e.g. {@code /api/v1/fuel-tanks/7}. */
    public String path() {
        return exchange.getRequestURI().getPath();
    }

    /**
     * Value of a path variable declared in the route template.
     *
     * @throws IllegalArgumentException if the route has no such variable (a programming error)
     */
    public String pathParam(String name) {
        String value = pathParams.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Route has no path variable '" + name + "'; available: " + pathParams.keySet());
        }
        return value;
    }

    /**
     * Path variable parsed as a positive {@code long} - the usual shape of an entity id.
     *
     * @throws BadRequestException if the value is not a positive integer
     */
    public long pathParamAsId(String name) {
        String value = pathParam(name);
        try {
            long id = Long.parseLong(value);
            if (id <= 0) {
                throw new BadRequestException("Path parameter '" + name + "' must be a positive integer");
            }
            return id;
        } catch (NumberFormatException e) {
            throw new BadRequestException("Path parameter '" + name + "' must be a positive integer", e);
        }
    }

    public Map<String, String> pathParams() {
        return pathParams;
    }

    public QueryParameters queryParams() {
        return queryParams;
    }

    /** First value of a header; header names are case-insensitive. */
    public Optional<String> header(String name) {
        return Optional.ofNullable(exchange.getRequestHeaders().getFirst(name));
    }

    public InetSocketAddress remoteAddress() {
        return exchange.getRemoteAddress();
    }

    /**
     * Request body bytes, read once and cached.
     *
     * <p>Two defenses against oversized bodies: a declared {@code Content-Length} above the
     * limit is rejected before reading anything; otherwise at most {@code limit + 1} bytes
     * are read, which detects a too-long chunked body without buffering all of it.
     *
     * @throws PayloadTooLargeException if the body exceeds the limit
     */
    public byte[] bodyBytes() {
        if (body != null) {
            return body;
        }
        Optional<String> declared = header("Content-Length");
        if (declared.isPresent() && parseContentLength(declared.get()) > maxBodyBytes) {
            throw new PayloadTooLargeException(maxBodyBytes);
        }
        try (InputStream in = exchange.getRequestBody()) {
            byte[] read = in.readNBytes(maxBodyBytes + 1);
            if (read.length > maxBodyBytes) {
                throw new PayloadTooLargeException(maxBodyBytes);
            }
            body = read;
            return body;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read request body", e);
        }
    }

    public String bodyAsString() {
        return new String(bodyBytes(), StandardCharsets.UTF_8);
    }

    private static long parseContentLength(String value) {
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException e) {
            throw new BadRequestException("Invalid Content-Length header", e);
        }
    }

    @Override
    public String toString() {
        return method + " " + path();
    }
}
