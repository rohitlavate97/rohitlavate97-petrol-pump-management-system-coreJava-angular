package com.petrolpump.repository.user;

import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Search semantics on the fake; the SQL version runs in the PostgreSQL test. */
class UserSearchTest {

    private InMemoryUserRepository users;

    private void user(String username, String fullName, UserStatus status, RoleCode... roles) {
        User user = new User(username, username + "@example.in", "$2a$04$hash", fullName);
        for (RoleCode role : roles) {
            user.grant(role);
        }
        user.changeStatus(status);
        users.save(user);
    }

    @BeforeEach
    void setUp() {
        users = new InMemoryUserRepository(Clock.systemUTC());
        user("asha.k", "Asha Kulkarni", UserStatus.ACTIVE, RoleCode.MANAGER, RoleCode.EMPLOYEE);
        user("ravi", "Ravi Sharma", UserStatus.ACTIVE, RoleCode.EMPLOYEE);
        user("meera", "Meera Iyer", UserStatus.LOCKED, RoleCode.EMPLOYEE);
        user("root", "System Owner", UserStatus.ACTIVE, RoleCode.SUPER_ADMIN);
    }

    private List<String> names(UserSearchCriteria criteria) {
        Page<User> page = users.search(criteria, new PageRequest(0, 20, Sort.by(Sort.Order.asc("username"))));
        return page.content().stream().map(User::username).toList();
    }

    @Test
    @DisplayName("filters by role, status and a case-insensitive term in username, e-mail or name")
    void filters() {
        assertEquals(List.of("asha.k", "meera", "ravi"), names(new UserSearchCriteria(RoleCode.EMPLOYEE, null, null)));
        assertEquals(List.of("asha.k", "ravi"), names(new UserSearchCriteria(RoleCode.EMPLOYEE, UserStatus.ACTIVE, null)));
        assertEquals(List.of("ravi"), names(new UserSearchCriteria(null, null, "SHARMA")));
        assertEquals(List.of("asha.k", "meera", "ravi", "root"), names(UserSearchCriteria.none()));
    }

    @Test
    @DisplayName("the term is normalized; blank means no filter; very long terms are refused")
    void criteria() {
        assertEquals("asha", new UserSearchCriteria(null, null, "  ASHA ").term());
        assertNull(new UserSearchCriteria(null, null, "   ").term());
        assertThrows(IllegalArgumentException.class, () -> new UserSearchCriteria(null, null, "x".repeat(101)));
    }

    @Test
    @DisplayName("counts only active holders of a role")
    void countActive() {
        assertEquals(2L, users.countActiveWithRole(RoleCode.EMPLOYEE));
        assertEquals(1L, users.countActiveWithRole(RoleCode.SUPER_ADMIN));
    }

    @Test
    @DisplayName("LIKE wildcards in search terms are escaped so they match literally")
    void escapeLike() {
        assertEquals("a\\_b", JdbcUserRepository.escapeLike("a_b"));
        assertEquals("100\\%", JdbcUserRepository.escapeLike("100%"));
        assertEquals("c:\\\\x", JdbcUserRepository.escapeLike("c:\\x"));
        assertEquals("plain", JdbcUserRepository.escapeLike("plain"));
    }
}
