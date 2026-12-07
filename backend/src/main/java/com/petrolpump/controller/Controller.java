package com.petrolpump.controller;

import com.petrolpump.server.Router;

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
}
