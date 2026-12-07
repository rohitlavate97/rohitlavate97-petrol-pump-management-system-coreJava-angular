package com.petrolpump.repository.user;

import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;

import java.util.Locale;

/**
 * Filters for the user list; every part is optional.
 *
 * @param role   users holding this role
 * @param status users in this status
 * @param term   case-insensitive substring of username, e-mail or full name; blank means none
 */
public record UserSearchCriteria(RoleCode role, UserStatus status, String term) {

    public static final int MAX_TERM_LENGTH = 100;

    public UserSearchCriteria {
        term = term == null || term.isBlank() ? null : term.strip().toLowerCase(Locale.ROOT);
        if (term != null && term.length() > MAX_TERM_LENGTH) {
            throw new IllegalArgumentException("Search term longer than " + MAX_TERM_LENGTH + " characters");
        }
    }

    public static UserSearchCriteria none() {
        return new UserSearchCriteria(null, null, null);
    }
}
