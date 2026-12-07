package com.petrolpump.service.user;

import com.petrolpump.dto.user.CurrentUserResponse;
import com.petrolpump.security.AuthenticatedUser;

/** The signed-in user's own profile. */
public interface UserProfileService {

    /**
     * Fresh from the database: the token may be up to 15 minutes old, the account state is current.
     * Permissions follow the account's current roles.
     *
     * @throws com.petrolpump.exception.UnauthenticatedException (401) if the account was deleted or
     *         is no longer active
     */
    CurrentUserResponse currentUser(AuthenticatedUser principal);
}
