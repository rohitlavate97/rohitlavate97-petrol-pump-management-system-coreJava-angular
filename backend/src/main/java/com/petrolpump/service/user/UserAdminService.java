package com.petrolpump.service.user;

import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.user.UserSearchCriteria;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.util.Set;

/** User administration: listing, roles and status (rules: {@link DefaultUserAdminService}). */
public interface UserAdminService {

    Page<UserResponse> list(UserSearchCriteria criteria, PageRequest request);

    /** @throws com.petrolpump.exception.ResourceNotFoundException (404) for unknown or deleted users */
    UserResponse get(long userId);

    /**
     * Replaces the user's roles with {@code newRoles} (at least one).
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) self-modification or last SUPER_ADMIN
     * @throws com.petrolpump.exception.AccessDeniedException (403) privileged account without PRIVILEGED_ROLE_ASSIGN
     */
    UserResponse changeRoles(AuthenticatedUser actor, long targetId, Set<RoleCode> newRoles, RequestMetadata metadata);

    /**
     * Sets the account status; re-activating also lifts a temporary login lock-out.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) self-modification or last SUPER_ADMIN
     * @throws com.petrolpump.exception.AccessDeniedException (403) privileged account without PRIVILEGED_ROLE_ASSIGN
     */
    UserResponse changeStatus(AuthenticatedUser actor, long targetId, UserStatus newStatus, RequestMetadata metadata);
}
