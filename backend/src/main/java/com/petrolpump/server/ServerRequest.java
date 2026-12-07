package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.NotImplementedException;
import com.petrolpump.exception.PayloadTooLargeException;
import com.petrolpump.exception.UnsupportedMediaTypeException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import com.petrolpump.util.JsonCodec;
import com.petrolpump.util.JsonCodecException;
import com.petrolpump.validation.Validator;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * View of an incoming request, as seen by middleware and {@link RequestHandler}s.
 *
 * <p>Created <em>before</em> routing, so that global middleware (request id, CORS) can run
 * for every request. Consequently:
 * <ul>
 *   <li>{@link #method()} and {@link #queryParams()} are parsed lazily - a malformed request
 *       fails inside the pipeline, where it becomes a proper error response;</li>
 *   <li>the matched route and its path parameters are bound by the dispatcher after routing.</li>
 * </ul>
 *
 * <p>Handlers never write to the connection: status, headers and body flow through
 * {@link ServerResponse}. One instance per request, used by one thread: not thread-safe.
 *
 * <p>Named {@code ServerRequest} rather than {@code HttpRequest} to avoid clashing with
 * {@code java.net.http.HttpRequest}, which tests import alongside it.
 */
public final class ServerRequest {

    /**
     * How much of a rejected (too large) body is read and discarded before responding.
     * Closing a socket that still has unread incoming data makes TCP send a reset, and the
     * client may then lose the 413 response it already received. Draining avoids that for
     * moderately oversized bodies; beyond this cap the connection is simply dropped.
     */
    static final long MAX_SWALLOW_BYTES = 4L * 1024 * 1024;

    private final HttpExchange exchange;
    private final int maxBodyBytes;
    private final JsonCodec jsonCodec;
    private final Map<AttributeKey<?>, Object> attributes = new HashMap<>();
    private HttpMethod method;
    private QueryParameters queryParams;
    private Route route;
    private Map<String, String> pathParams = Map.of();
    private byte[] body;

    public ServerRequest(HttpExchange exchange, int maxBodyBytes, JsonCodec jsonCodec) {
        this.exchange = Objects.requireNonNull(exchange, "exchange");
        this.maxBodyBytes = maxBodyBytes;
        this.jsonCodec = Objects.requireNonNull(jsonCodec, "jsonCodec");
    }

    /** Uses the shared default {@link JsonCodec}. */
    public ServerRequest(HttpExchange exchange, int maxBodyBytes) {
        this(exchange, maxBodyBytes, JsonCodec.defaultCodec());
    }

    /** The method exactly as sent by the client (may be one we don't support). */
    public String rawMethod() {
        return exchange.getRequestMethod();
    }

    /**
     * @throws NotImplementedException (501) if the method is not supported
     */
    public HttpMethod method() {
        if (method == null) {
            method = HttpMethod.from(rawMethod())
                    .orElseThrow(() -> new NotImplementedException("Method " + rawMethod() + " is not supported"));
        }
        return method;
    }

    /** The decoded request path, e.g. {@code /api/v1/fuel-tanks/7}. */
    public String path() {
        return exchange.getRequestURI().getPath();
    }

    /** The path as sent, still percent-encoded - what routing and access logs use. */
    public String rawPath() {
        return exchange.getRequestURI().getRawPath();
    }

    /** Binds the routing result; called once by the dispatcher. */
    void bindRoute(Route matchedRoute, Map<String, String> params) {
        if (route != null) {
            throw new IllegalStateException("Route already bound: " + route);
        }
        this.route = Objects.requireNonNull(matchedRoute, "matchedRoute");
        this.pathParams = Map.copyOf(params);
    }

    /** The matched route; empty until routing has happened (e.g. inside global middleware). */
    public Optional<Route> route() {
        return Optional.ofNullable(route);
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

    /**
     * @throws BadRequestException on malformed percent-encoding or too many parameters
     */
    public QueryParameters queryParams() {
        if (queryParams == null) {
            queryParams = QueryParameters.parse(exchange.getRequestURI().getRawQuery());
        }
        return queryParams;
    }

    /** First value of a header; header names are case-insensitive. */
    /**
     * A cookie sent by the client ({@code Cookie: a=1; b=2}), or empty. If a name appears twice,
     * the first wins (browsers send the most specific path first).
     */
    public Optional<String> cookie(String name) {
        Objects.requireNonNull(name, "name");
        return header("Cookie").flatMap(header -> {
            for (String pair : header.split(";")) {
                int equals = pair.indexOf('=');
                if (equals > 0 && pair.substring(0, equals).strip().equals(name)) {
                    String value = pair.substring(equals + 1).strip();
                    if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                        value = value.substring(1, value.length() - 1);
                    }
                    return Optional.of(value);
                }
            }
            return Optional.empty();
        });
    }

    public Optional<String> header(String name) {
        return Optional.ofNullable(exchange.getRequestHeaders().getFirst(name));
    }

    public InetSocketAddress remoteAddress() {
        return exchange.getRemoteAddress();
    }

    public <T> void setAttribute(AttributeKey<T> key, T value) {
        // Class.cast checks at runtime what the generic signature promises at compile time.
        attributes.put(key, key.type().cast(Objects.requireNonNull(value, "value")));
    }

    public <T> Optional<T> attribute(AttributeKey<T> key) {
        return Optional.ofNullable(attributes.get(key)).map(key.type()::cast);
    }

    /**
     * Request body bytes, read once and cached.
     *
     * <p>Two defenses against oversized bodies: a declared {@code Content-Length} above the
     * limit is rejected without buffering it; otherwise at most {@code limit + 1} bytes are
     * buffered, which detects a too-long chunked body. In both cases a bounded amount of the
     * rest is drained (see {@link #MAX_SWALLOW_BYTES}) so the 413 reaches the client.
     *
     * @throws PayloadTooLargeException if the body exceeds the limit
     */
    public byte[] bodyBytes() {
        if (body != null) {
            return body;
        }
        try (InputStream in = exchange.getRequestBody()) {
            Optional<String> declared = header("Content-Length");
            if (declared.isPresent() && parseContentLength(declared.get()) > maxBodyBytes) {
                discard(in, MAX_SWALLOW_BYTES);
                throw new PayloadTooLargeException(maxBodyBytes);
            }
            byte[] read = in.readNBytes(maxBodyBytes + 1);
            if (read.length > maxBodyBytes) {
                discard(in, MAX_SWALLOW_BYTES);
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

    /**
     * Reads the JSON body into {@code type}, typically an immutable request record.
     *
     * <ol>
     *   <li>{@code Content-Type} must be {@code application/json} (charset, if given, UTF-8)
     *       - otherwise {@code 415}. Checking it stops form posts and plain-text bodies early
     *       and is one of the conditions that force browsers into a CORS preflight.</li>
     *   <li>The body must not be empty or the JSON literal {@code null} - otherwise {@code 400}.</li>
     *   <li>Malformed JSON, unknown fields and wrong types become {@code 400} with a
     *       client-safe message naming the field.</li>
     * </ol>
     */
    public <T> T bodyAs(Class<T> type) {
        requireJsonContentType();
        byte[] bytes = bodyBytes();
        if (new String(bytes, StandardCharsets.UTF_8).isBlank()) {
            throw new BadRequestException("Request body is required");
        }
        T value;
        try {
            value = jsonCodec.read(bytes, type);
        } catch (JsonCodecException e) {
            throw new BadRequestException(e.getMessage(), e);
        }
        if (value == null) {
            throw new BadRequestException("Request body must be a JSON object, not null");
        }
        return value;
    }

    /**
     * Reads the JSON body and validates it in one step: malformed input is a {@code 400},
     * well-formed but invalid input a {@code 422} listing every field error.
     *
     * <p>{@code Validator<? super T>} lets a validator written for a supertype (or an
     * interface the DTO implements) be reused.
     */
    public <T> T bodyAs(Class<T> type, Validator<? super T> validator) {
        T value = bodyAs(type);
        validator.validate(value).throwIfInvalid();
        return value;
    }

    /**
     * Paging from the query string: {@code ?page=0&size=20&sort=name,asc&sort=createdAt,desc}.
     *
     * <ul>
     *   <li>{@code page}: zero-based, default 0; {@code size}: 1-100, default 20.</li>
     *   <li>{@code sort}: repeatable, {@code field} or {@code field,asc|desc} (default asc); only
     *       fields in the resource's {@link SortFields} whitelist; none given means the default.</li>
     * </ul>
     *
     * @throws BadRequestException (400) for any invalid value, naming the parameter
     */
    public PageRequest pageRequest(SortFields sortFields) {
        QueryParameters query = queryParams();
        int page = query.intValue("page", 0);
        int size = query.intValue("size", PageRequest.DEFAULT_SIZE);
        if (page < 0) {
            throw new BadRequestException("Query parameter 'page' must be >= 0");
        }
        if (size < 1 || size > PageRequest.MAX_SIZE) {
            throw new BadRequestException("Query parameter 'size' must be between 1 and " + PageRequest.MAX_SIZE);
        }
        try {
            List<Sort.Order> orders = new ArrayList<>();
            for (String value : query.all("sort")) {
                if (!value.isBlank()) {
                    orders.add(parseOrder(value));
                }
            }
            return new PageRequest(page, size, sortFields.resolve(orders));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage(), e);
        }
    }

    private static Sort.Order parseOrder(String value) {
        String[] parts = value.split(",", -1);
        if (parts.length > 2) {
            throw new IllegalArgumentException("Query parameter 'sort' must be 'field' or 'field,asc|desc' but was '" + value + "'");
        }
        Sort.Direction direction = parts.length == 2 ? Sort.Direction.parse(parts[1]) : Sort.Direction.ASC;
        return new Sort.Order(parts[0].strip(), direction);
    }

    private void requireJsonContentType() {
        String contentType = header("Content-Type").orElseThrow(() ->
                new UnsupportedMediaTypeException("Content-Type header is required; use application/json"));
        String[] parts = contentType.split(";");
        if (!parts[0].strip().toLowerCase(Locale.ROOT).equals("application/json")) {
            throw new UnsupportedMediaTypeException("Content-Type " + parts[0].strip() + " is not supported; use application/json");
        }
        for (int i = 1; i < parts.length; i++) {
            String[] parameter = parts[i].split("=", 2);
            if (parameter.length == 2 && parameter[0].strip().equalsIgnoreCase("charset")
                    && !parameter[1].strip().replace("\"", "").equalsIgnoreCase("utf-8")) {
                throw new UnsupportedMediaTypeException("Only UTF-8 encoded JSON is supported");
            }
        }
    }

    /** Reads and throws away at most {@code limit} bytes. */
    private static void discard(InputStream in, long limit) throws IOException {
        byte[] buffer = new byte[8192];
        long remaining = limit;
        int read;
        while (remaining > 0 && (read = in.read(buffer, 0, (int) Math.min(buffer.length, remaining))) != -1) {
            remaining -= read;
        }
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
        return rawMethod() + " " + rawPath();
    }
}
