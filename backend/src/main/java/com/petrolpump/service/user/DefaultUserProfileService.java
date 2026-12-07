package com.petrolpump.service.user;

import com.petrolpump.dto.user.CurrentUserResponse;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.mapper.UserMapper;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.RolePermissions;

import java.util.Objects;

/**
 * Reads the caller's account. A JWT stays valid until it expires even if the account is disabled
 * in the meantime - stateless tokens can't be recalled - so this endpoint re-checks the account and
 * answers 401 for deleted or inactive ones. (Phase 7E shortens the exposure further: refresh tokens
 * are checked against the database on every refresh.)
 */
public final class DefaultUserProfileService implements UserProfileService {

    private final UserRepository users;

    public DefaultUserProfileService(UserRepository users) {
        this.users = Objects.requireNonNull(users, "users");
    }

    @Override
    public CurrentUserResponse currentUser(AuthenticatedUser principal) {
        return users.findById(principal.userId())
                .filter(user -> user.status() == UserStatus.ACTIVE)
                .map(user -> new CurrentUserResponse(UserMapper.toResponse(user),
                        RolePermissions.of(user.roles()).stream().map(Enum::name).toList()))
                .orElseThrow(() -> new UnauthenticatedException("Account is no longer active"));
    }
}
