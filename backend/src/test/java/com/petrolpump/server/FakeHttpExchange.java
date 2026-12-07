package com.petrolpump.server;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpPrincipal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * In-memory {@link HttpExchange} for unit-testing handlers without opening a socket.
 * Records the status, headers, body and whether {@code close()} was called.
 */
public final class FakeHttpExchange extends HttpExchange {

    private final String method;
    private final URI uri;
    private final Headers requestHeaders = new Headers();
    private final Headers responseHeaders = new Headers();
    private final InputStream requestBody;
    private final ByteArrayOutputStream responseBody = new ByteArrayOutputStream();
    private final Map<String, Object> attributes = new HashMap<>();
    private int responseCode = -1;
    private long declaredLength = Long.MIN_VALUE;
    private boolean closed;

    public FakeHttpExchange(String method, String uri) {
        this(method, uri, "");
    }

    public FakeHttpExchange(String method, String uri, String body) {
        this.method = method;
        this.uri = URI.create(uri);
        this.requestBody = new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
    }

    /** Adds a request header and returns this, for fluent test setup. */
    public FakeHttpExchange withRequestHeader(String name, String value) {
        requestHeaders.add(name, value);
        return this;
    }

    public String responseBodyAsString() {
        return responseBody.toString(StandardCharsets.UTF_8);
    }

    public long declaredLength() {
        return declaredLength;
    }

    public boolean isClosed() {
        return closed;
    }

    @Override public Headers getRequestHeaders() { return requestHeaders; }
    @Override public Headers getResponseHeaders() { return responseHeaders; }
    @Override public URI getRequestURI() { return uri; }
    @Override public String getRequestMethod() { return method; }
    @Override public HttpContext getHttpContext() { return null; }
    @Override public void close() { closed = true; }
    @Override public InputStream getRequestBody() { return requestBody; }
    @Override public OutputStream getResponseBody() { return responseBody; }

    @Override
    public void sendResponseHeaders(int rCode, long responseLength) {
        if (responseCode != -1) {
            throw new IllegalStateException("headers already sent");
        }
        if (closed) {
            throw new IllegalStateException("exchange already closed");
        }
        responseCode = rCode;
        declaredLength = responseLength;
    }

    @Override public InetSocketAddress getRemoteAddress() { return new InetSocketAddress("127.0.0.1", 50000); }
    @Override public int getResponseCode() { return responseCode; }
    @Override public InetSocketAddress getLocalAddress() { return new InetSocketAddress("127.0.0.1", 8080); }
    @Override public String getProtocol() { return "HTTP/1.1"; }
    @Override public Object getAttribute(String name) { return attributes.get(name); }
    @Override public void setAttribute(String name, Object value) { attributes.put(name, value); }
    @Override public void setStreams(InputStream i, OutputStream o) { throw new UnsupportedOperationException(); }
    @Override public HttpPrincipal getPrincipal() { return null; }
}
