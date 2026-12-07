package com.petrolpump.server;

/**
 * Application-level request handler: receives an {@link HttpRequest}, returns an
 * {@link HttpResponse}. A functional interface, so simple routes can be lambdas.
 *
 * <p>Handlers signal failures by throwing - an {@code ApiException} for expected errors
 * (400, 404, 409...) and anything else for unexpected ones (500). They never write to the
 * connection themselves.
 */
@FunctionalInterface
public interface RequestHandler {

    HttpResponse handle(HttpRequest request) throws Exception;
}
