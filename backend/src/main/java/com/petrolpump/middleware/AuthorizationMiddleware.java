package com.petrolpump.middleware;

import com.petrolpump.enums.Permission;
import com.petrolpump.exception.AccessDeniedException;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.server.Middleware;
import com.petrolpump.server.Route;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Route middleware enforcing the permission a route requires, after {@link AuthenticationMiddleware}
 * has established who is calling.
 *
 * <ul>
 *   <li>401 (authentication) = "we don't know who you are"; 403 (here) = "we know, and the answer is no".</li>
 *   <li>Permissions come from the roles in the access token ({@code RolePermissions}): no database
 *       lookup; a role change takes effect when the user's next access token is issued (≤ 15 min).</li>
 *   <li>Installed in the wrong order (before authentication), it fails loudly with 500 instead of
 *       letting requests through.</li>
 * </ul>
 */
public final class AuthorizationMiddleware implements Middleware {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationMiddleware.class);

    @Override
    public ServerResponse handle(ServerRequest request, Next next) throws Exception {
        Route route = request.route()
                .orElseThrow(() -> new IllegalStateException("AuthorizationMiddleware must run as route middleware"));
        Permission required = route.permission();
        if (required != null) {
            AuthenticatedUser user = request.attribute(AuthenticationMiddleware.PRINCIPAL).orElseThrow(() ->
                    new IllegalStateException("AuthorizationMiddleware must run after AuthenticationMiddleware"));
            if (!user.hasPermission(required)) {
                log.info("User {} denied {} (requires {})", user.userId(), route, required);
                throw new AccessDeniedException("You do not have permission to perform this action");
            }
        }
        return next.proceed(request);
    }
}
