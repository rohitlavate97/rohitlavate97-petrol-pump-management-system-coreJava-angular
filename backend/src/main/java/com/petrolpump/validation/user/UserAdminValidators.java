package com.petrolpump.validation.user;

import com.petrolpump.dto.user.ChangeRolesRequest;
import com.petrolpump.dto.user.ChangeStatusRequest;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Validation for the user administration endpoints. Values are exact enum names (upper case). */
public final class UserAdminValidators {

    static final Set<String> ROLE_NAMES = names(RoleCode.values());
    static final Set<String> STATUS_NAMES = names(UserStatus.values());

    public static final Validator<ChangeRolesRequest> CHANGE_ROLES = Validator.forType(ChangeRolesRequest.class)
            .field("roles", ChangeRolesRequest::roles, Rules.notEmpty(), Rules.maxSize(RoleCode.values().length),
                    Rule.<List<String>>of(roles -> roles.stream().allMatch(ROLE_NAMES::contains),
                            "must contain only " + String.join(", ", ROLE_NAMES.stream().sorted().toList())),
                    Rule.<List<String>>of(roles -> roles.stream().distinct().count() == roles.size(), "must not repeat a role"))
            .build();

    public static final Validator<ChangeStatusRequest> CHANGE_STATUS = Validator.forType(ChangeStatusRequest.class)
            .field("status", ChangeStatusRequest::status, Rules.notBlank(), Rules.oneOf(STATUS_NAMES))
            .build();

    private UserAdminValidators() {
        throw new AssertionError("Utility class");
    }

    private static Set<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).collect(Collectors.toUnmodifiableSet());
    }
}
