package com.petrolpump.service.auth;

import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.service.RequestMetadata;

/** Self-service account creation for customers. */
public interface RegistrationService {

    /**
     * @param request an already validated request
     * @throws com.petrolpump.exception.DuplicateResourceException (409) if the username or e-mail is taken
     */
    UserResponse register(RegisterRequest request, RequestMetadata metadata);
}
