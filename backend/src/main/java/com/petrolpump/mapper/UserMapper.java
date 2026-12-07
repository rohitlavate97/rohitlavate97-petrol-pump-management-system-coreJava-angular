package com.petrolpump.mapper;

import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.entity.User;

/** Entity to API mapping for users. Pure: no I/O, no validation. */
public final class UserMapper {

    private UserMapper() {
        throw new AssertionError("Utility class");
    }

    /** Roles in declaration order (EnumSet iteration), so the JSON is stable. */
    public static UserResponse toResponse(User user) {
        return new UserResponse(user.id(), user.username(), user.email(), user.fullName(), user.phone(),
                user.status().name(), user.roles().stream().map(Enum::name).toList(), user.createdAt());
    }
}
