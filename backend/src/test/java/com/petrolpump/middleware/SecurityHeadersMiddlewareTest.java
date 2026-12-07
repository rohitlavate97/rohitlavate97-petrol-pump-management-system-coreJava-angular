package com.petrolpump.middleware;

import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SecurityHeadersMiddlewareTest {

    private final SecurityHeadersMiddleware middleware = new SecurityHeadersMiddleware();
    private final ServerRequest request = new ServerRequest(new FakeHttpExchange("GET", "/x"), 10);

    @Test
    @DisplayName("adds all security headers to success and error responses")
    void addsHeaders() throws Exception {
        for (ServerResponse inner : new ServerResponse[] {
                ServerResponse.ok("ok", null), ServerResponse.error(404, "ROUTE_NOT_FOUND", "no"), ServerResponse.noContent()}) {
            ServerResponse response = middleware.handle(request, r -> inner);

            SecurityHeadersMiddleware.HEADERS.forEach((name, value) -> assertEquals(value, response.headers().get(name), name));
        }
    }

    @Test
    @DisplayName("keeps a header the handler set itself")
    void keepsHandlerHeader() throws Exception {
        ServerResponse response = middleware.handle(request,
                r -> ServerResponse.ok("ok", null).withHeader("Cache-Control", "public, max-age=300"));

        assertEquals("public, max-age=300", response.headers().get("Cache-Control"));
        assertEquals("nosniff", response.headers().get("X-Content-Type-Options"));
    }
}
