package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MiddlewareChainTest {

    private final List<String> trace = new ArrayList<>();

    private Middleware tracing(String name) {
        return (request, next) -> {
            trace.add(name + ">");
            ServerResponse response = next.proceed(request);
            trace.add("<" + name);
            return response.withHeader("X-" + name, "seen");
        };
    }

    private Middleware.Next terminal(ServerResponse response) {
        return request -> {
            trace.add("terminal");
            return response;
        };
    }

    private static ServerRequest request() {
        return new ServerRequest(new FakeHttpExchange("GET", "/x"), 10);
    }

    @Test
    @DisplayName("runs middleware in order around the terminal and unwinds in reverse")
    void ordering() throws Exception {
        MiddlewareChain chain = MiddlewareChain.of(List.of(tracing("A"), tracing("B")));

        ServerResponse response = chain.execute(request(), terminal(ServerResponse.ok("ok", null)));

        assertEquals(List.of("A>", "B>", "terminal", "<B", "<A"), trace);
        assertEquals("seen", response.headers().get("X-A"));
        assertEquals("seen", response.headers().get("X-B"));
    }

    @Test
    @DisplayName("a middleware can short-circuit; later middleware and the terminal never run")
    void shortCircuit() throws Exception {
        ServerResponse preflight = ServerResponse.noContent();
        Middleware stop = (request, next) -> preflight;
        MiddlewareChain chain = MiddlewareChain.of(List.of(tracing("A"), stop, tracing("C")));

        ServerResponse response = chain.execute(request(), terminal(ServerResponse.ok("ok", null)));

        assertEquals(List.of("A>", "<A"), trace);
        assertEquals(204, response.status());
    }

    @Test
    @DisplayName("an empty chain calls the terminal directly")
    void empty() throws Exception {
        ServerResponse ok = ServerResponse.ok("ok", null);

        assertSame(ok, MiddlewareChain.empty().execute(request(), terminal(ok)));
        assertEquals(0, MiddlewareChain.of(List.of()).size());
    }

    @Test
    @DisplayName("exceptions propagate through middleware that does not catch them")
    void exceptionsPropagate() {
        MiddlewareChain chain = MiddlewareChain.of(List.of(tracing("A")));

        assertThrows(IllegalStateException.class, () -> chain.execute(request(), r -> {
            throw new IllegalStateException("boom");
        }));
        assertEquals(List.of("A>"), trace);
    }

    @Test
    @DisplayName("the chain copies its list; later changes to the source list have no effect")
    void immutable() throws Exception {
        List<Middleware> source = new ArrayList<>(List.of(tracing("A")));
        MiddlewareChain chain = MiddlewareChain.of(source);
        source.add(tracing("B"));

        chain.execute(request(), terminal(ServerResponse.ok("ok", null)));

        assertEquals(List.of("A>", "terminal", "<A"), trace);
    }
}
