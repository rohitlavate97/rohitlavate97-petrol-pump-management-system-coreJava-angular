package com.petrolpump.controller.user;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.QueryParams;
import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.user.ChangeRolesRequest;
import com.petrolpump.dto.user.ChangeStatusRequest;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.repository.user.JdbcUserRepository;
import com.petrolpump.repository.user.UserSearchCriteria;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.user.UserAdminService;
import com.petrolpump.validation.user.UserAdminValidators;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** User administration. Every route requires a permission (checked by the authorization middleware). */
public final class UserAdminController implements Controller {

    public static final String USERS = AppConstants.API_BASE_PATH + "/users";
    public static final String USER = USERS + "/{id}";
    public static final String ROLES = USER + "/roles";
    public static final String STATUS = USER + "/status";

    private final UserAdminService service;

    public UserAdminController(UserAdminService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.get(USERS, Permission.USER_READ, this::list);
        routes.get(USER, Permission.USER_READ, this::get);
        routes.put(ROLES, Permission.USER_MANAGE, this::changeRoles);
        routes.patch(STATUS, Permission.USER_MANAGE, this::changeStatus);
    }

    /** {@code GET /users?role=&status=&q=&page=&size=&sort=}. */
    ServerResponse list(ServerRequest request) {
        UserSearchCriteria criteria = new UserSearchCriteria(QueryParams.enumParam(request, "role", RoleCode.class),
                QueryParams.enumParam(request, "status", UserStatus.class), QueryParams.termParam(request, "q"));
        Page<UserResponse> page = service.list(criteria, request.pageRequest(JdbcUserRepository.SORT_FIELDS));
        return ServerResponse.ok("Users", PageResponse.from(page));
    }

    ServerResponse get(ServerRequest request) {
        return ServerResponse.ok("User", service.get(request.pathParamAsId("id")));
    }

    /** {@code PUT}: the body is the complete new role set, so repeating the call changes nothing. */
    ServerResponse changeRoles(ServerRequest request) {
        ChangeRolesRequest body = request.bodyAs(ChangeRolesRequest.class, UserAdminValidators.CHANGE_ROLES);
        Set<RoleCode> roles = EnumSet.noneOf(RoleCode.class);
        body.roles().forEach(name -> roles.add(RoleCode.valueOf(name)));
        UserResponse user = service.changeRoles(Controller.principalOf(request), request.pathParamAsId("id"), roles,
                Controller.metadataOf(request));
        return ServerResponse.ok("Roles updated", user);
    }

    ServerResponse changeStatus(ServerRequest request) {
        ChangeStatusRequest body = request.bodyAs(ChangeStatusRequest.class, UserAdminValidators.CHANGE_STATUS);
        UserResponse user = service.changeStatus(Controller.principalOf(request), request.pathParamAsId("id"),
                UserStatus.valueOf(body.status()), Controller.metadataOf(request));
        return ServerResponse.ok("Status updated", user);
    }
}
