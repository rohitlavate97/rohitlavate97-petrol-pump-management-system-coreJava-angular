package com.petrolpump.controller;

import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.server.ExceptionMapper;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.service.RequestMetadata;

import java.net.InetSocketAddress;

/**
 * A feature's HTTP entry point. Each controller registers its own routes, so adding a module
 * means adding one controller to the composition root - no central route table to edit
 * (open/closed principle).
 *
 * <pre>{@code
 * public final class FuelCategoryController implements Controller {
 *     public void registerRoutes(Router.Builder routes) {
 *         routes.get(BASE, this::list)
 *               .post(BASE, this::create)
 *               .get(BASE + "/{id}", this::get);
 *     }
 * }
 * }</pre>
 *
 * <p>Controllers translate HTTP to service calls and back: they parse and validate the request,
 * call a service, and wrap the result in a response. They hold no business rules and no SQL.
 */
@FunctionalInterface
public interface Controller {

    void registerRoutes(Router.Builder routes);

    /**
     * The authenticated caller of an authenticated route.
     *
     * @throws IllegalStateException if there is none - the route is public or the authentication
     *         middleware is missing: a programming error (500), never a client error
     */
    static AuthenticatedUser principalOf(ServerRequest request) {
        return request.attribute(AuthenticationMiddleware.PRINCIPAL).orElseThrow(() -> new IllegalStateException(
                "No authenticated user for " + request + ": public route or authentication middleware not installed"));
    }

    /**
     * Request id and client address for audit records, so services receive them without depending
     * on HTTP types.
     */
    static RequestMetadata metadataOf(ServerRequest request) {
        String requestId = request.attribute(ExceptionMapper.REQUEST_ID).orElse(null);
        InetSocketAddress remote = request.remoteAddress();
        String ip = remote == null || remote.getAddress() == null ? null : remote.getAddress().getHostAddress();
        return new RequestMetadata(requestId, ip, request.header("User-Agent").orElse(null));
    }
}
