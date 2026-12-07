package com.petrolpump.dto.user;

import java.util.List;

/** Body of {@code PUT /api/v1/users/{id}/roles}: the complete new set of role names. */
public record ChangeRolesRequest(List<String> roles) {
}
