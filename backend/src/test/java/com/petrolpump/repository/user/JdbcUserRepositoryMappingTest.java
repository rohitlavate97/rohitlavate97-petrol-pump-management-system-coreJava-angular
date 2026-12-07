package com.petrolpump.repository.user;

import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcUserRepositoryMappingTest {

    @Test
    @DisplayName("maps a users row with aggregated role codes; the SQL array is freed")
    void mapsRow() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        Array roles = mock(Array.class);
        OffsetDateTime created = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        when(rs.getLong("id")).thenReturn(7L);
        when(rs.getString("username")).thenReturn("asha.k");
        when(rs.getString("email")).thenReturn("asha.k@example.in");
        when(rs.getString("password_hash")).thenReturn("$2a$12$hash");
        when(rs.getString("full_name")).thenReturn("Asha Kulkarni");
        when(rs.getString("status")).thenReturn("ACTIVE");
        when(rs.getInt("failed_login_attempts")).thenReturn(1);
        when(rs.getObject("created_at", OffsetDateTime.class)).thenReturn(created);
        when(rs.getObject("locked_until", OffsetDateTime.class)).thenReturn(created.plusMinutes(15));
        when(rs.getObject("updated_at", OffsetDateTime.class)).thenReturn(created);
        when(rs.getArray("role_codes")).thenReturn(roles);
        when(roles.getArray()).thenReturn(new String[] {"EMPLOYEE", "MANAGER"});

        User user = JdbcUserRepository.USER_ROW.mapRow(rs, 0);

        assertEquals(7L, user.id());
        assertEquals("asha.k", user.username());
        assertEquals(UserStatus.ACTIVE, user.status());
        assertEquals(1, user.failedLoginAttempts());
        assertEquals(Set.of(RoleCode.EMPLOYEE, RoleCode.MANAGER), user.roles());
        assertEquals(created.plusMinutes(15).toInstant(), user.lockedUntil());
        verify(roles).free();
    }

    @Test
    @DisplayName("an empty role array or SQL NULL gives no roles")
    void emptyRoles() throws SQLException {
        Array empty = mock(Array.class);
        when(empty.getArray()).thenReturn(new String[0]);

        assertEquals(EnumSet.noneOf(RoleCode.class), JdbcUserRepository.roles(empty));
        assertEquals(EnumSet.noneOf(RoleCode.class), JdbcUserRepository.roles(null));
    }

    @Test
    @DisplayName("the in-memory fake looks users up case-insensitively")
    void fakeLookups() {
        InMemoryUserRepository repository = new InMemoryUserRepository(Clock.systemUTC());
        repository.save(new User("asha.k", "asha.k@example.in", "$2a$12$hash", "Asha"));

        assertEquals("asha.k", repository.findByUsername("ASHA.K").orElseThrow().username());
        assertEquals(true, repository.existsByEmail(" Asha.K@Example.IN "));
        assertEquals(false, repository.existsByUsername("ravi"));
    }

    @Test
    @DisplayName("the fake rejects duplicate usernames and e-mails like the database's unique indexes")
    void fakeUniqueness() {
        InMemoryUserRepository repository = new InMemoryUserRepository(Clock.systemUTC());
        repository.save(new User("asha.k", "asha.k@example.in", "$2a$12$hash", "Asha"));

        DataIntegrityViolationException sameName = assertThrows(
                DataIntegrityViolationException.class,
                () -> repository.save(new User("ASHA.K", "other@example.in", "$2a$12$hash", "Asha 2")));
        DataIntegrityViolationException sameEmail = assertThrows(
                DataIntegrityViolationException.class,
                () -> repository.save(new User("ravi", "Asha.K@example.in", "$2a$12$hash", "Ravi")));

        assertEquals("users_username_key", sameName.constraint());
        assertEquals("users_email_key", sameEmail.constraint());
    }
}
