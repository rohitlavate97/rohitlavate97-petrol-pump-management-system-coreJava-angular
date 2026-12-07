package com.petrolpump.mapper;

import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.entity.User;
import com.petrolpump.entity.UserRestorer;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class UserMapperTest {

    private static final String HASH = "$2a$04$abcdefghijklmnopqrstuuJ1lXQh8tFzGQ5YHMd1E2uO4UuCbFi2y";

    @Test
    @DisplayName("maps the public profile with roles in declaration order and no hash")
    void toResponse() {
        User user = UserRestorer.restore(7, "asha.k", "asha@example.in", HASH, "Asha", null, UserStatus.ACTIVE, 0, null, null,
                Instant.parse("2026-11-23T04:30:00Z"), Instant.parse("2026-11-23T04:30:00Z"),
                Set.of(RoleCode.CUSTOMER, RoleCode.ADMIN));

        UserResponse response = UserMapper.toResponse(user);

        assertEquals(List.of("ADMIN", "CUSTOMER"), response.roles());
        assertEquals("ACTIVE", response.status());
        assertFalse(JsonCodec.defaultCodec().writeString(response).contains(HASH), "the hash must not reach JSON");
    }
}
