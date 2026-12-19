package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Profile edits can't raise privileges; admin edits and deletions revoke sessions. */
class UserAccountSecurityTest {

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final AuthUserPrincipal self = new AuthUserPrincipal(2L, "u@example.com", "USER", "", "");
    private final AuthUserPrincipal admin = new AuthUserPrincipal(1L, "admin@example.com", "ADMIN", "", "");
    private UserRepository users;
    private HotelRepository hotels;
    private GovernanceService governance;
    private UserAccountService service;
    private User user;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        hotels = mock(HotelRepository.class);
        governance = mock(GovernanceService.class);
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(hotels.findByManagerIdOrderByCreatedAtDesc(any())).thenReturn(List.of());
        service = new UserAccountService(users, hotels, governance, encoder);
        user = new User();
        user.setId(2L);
        user.setEmail("u@example.com");
        user.setFirstName("Old");
        user.setLastName("Name");
        user.setPasswordHash("old-hash");
        when(users.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(user));
    }

    private static HttpStatus statusOf(org.junit.jupiter.api.function.Executable call) {
        return HttpStatus.valueOf(assertThrows(ResponseStatusException.class, call).getStatusCode().value());
    }

    @Test
    void profileUpdateIgnoresPrivilegedFields() {
        Map<String, Object> req = new HashMap<>(Map.of(
                "username", "Jane van Doe", "role", "ADMIN", "is_active", false, "is_verified", true,
                "is_two_factor_enabled", false, "email", "evil@example.com", "password", "hacked-password"));
        user.setIsTwoFactorEnabled(true);

        service.updateOwnProfile(self, req);

        assertEquals("Jane", user.getFirstName());
        assertEquals("van Doe", user.getLastName());
        assertEquals("USER", user.getRole());
        assertEquals("u@example.com", user.getEmail());
        assertEquals("old-hash", user.getPasswordHash());
        assertTrue(user.getIsActive());
        assertFalse(user.getIsVerified());
        assertTrue(user.getIsTwoFactorEnabled());
    }

    @Test
    void profileUpdateStoresPreferences() {
        service.updateOwnProfile(self, Map.of("dob", "1990-05-15", "city", "Kandy", "currency", "lkr",
                "email_preferences", Map.of("promos", false, "bookings", true)));
        assertEquals("1990-05-15", user.getDateOfBirth().toString());
        assertEquals("Kandy", user.getCity());
        assertEquals("LKR", user.getCurrency());
        assertFalse(user.getEmailPromos());
        assertTrue(user.getEmailBookings());
    }

    @Test
    void badProfileValuesAreRejected() {
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(() -> service.updateOwnProfile(self, Map.of("dob", "2999-01-01"))));
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(() -> service.updateOwnProfile(self, Map.of("currency", "<b>"))));
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(() -> service.updateOwnProfile(self,
                Map.of("profile_image", "javascript:alert(1)"))));
        assertNull(user.getAvatarUrl());
    }

    @Test
    void adminCreatesUserWithHashedPasswordAndCheckedRole() {
        User created = service.createByAdmin(Map.of("email", " New@Example.com ", "password", "long-enough",
                "first_name", "Ann", "role", "hotel_manager"));
        assertEquals("new@example.com", created.getEmail());
        assertEquals("HOTEL_MANAGER", created.getRole());
        assertTrue(encoder.matches("long-enough", created.getPasswordHash()));

        assertEquals(HttpStatus.BAD_REQUEST, statusOf(() -> service.createByAdmin(
                Map.of("email", "a@example.com", "password", "short", "first_name", "A"))));
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(() -> service.createByAdmin(
                Map.of("email", "a@example.com", "password", "long-enough", "first_name", "A", "role", "ROOT"))));
    }

    @Test
    void emailMustBeUnique() {
        User other = new User();
        other.setId(3L);
        when(users.findByEmailAndDeletedAtIsNull("taken@example.com")).thenReturn(Optional.of(other));
        assertEquals(HttpStatus.CONFLICT, statusOf(() -> service.updateByAdmin(2L, Map.of("email", "taken@example.com"), admin)));
    }

    @Test
    void newPasswordOrEmailSignsTheUserOut() {
        service.updateByAdmin(2L, Map.of("email", "u@example.com", "phone", "123"), admin);
        assertEquals(0, user.getTokenVersion(), "contact-only edits keep the session");

        service.updateByAdmin(2L, Map.of("password", "a-new-password"), admin);
        assertEquals(1, user.getTokenVersion());
        assertTrue(encoder.matches("a-new-password", user.getPasswordHash()));
    }

    @Test
    void roleChangesGoThroughTheGuardedPath() {
        service.updateByAdmin(2L, Map.of("role", "user"), admin);
        verify(governance, never()).updateUserRole(any(), any(), any());
        service.updateByAdmin(2L, Map.of("role", "admin"), admin);
        verify(governance).updateUserRole(2L, "ADMIN", admin);
    }

    @Test
    void deletionErasesPersonalDataAndRevokesSessions() {
        user.setPhone("123");
        service.deleteByAdmin(2L, admin);
        assertNotNull(user.getDeletedAt());
        assertNull(user.getPasswordHash());
        assertNull(user.getPhone());
        assertFalse(user.getEmail().contains("u@example.com"));
        assertFalse(user.getIsActive());
        assertEquals(1, user.getTokenVersion());
    }

    @Test
    void cannotDeleteSelfOrAManagerWithHotels() {
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(() -> service.deleteByAdmin(1L, admin)));
        when(hotels.findByManagerIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(new Hotel()));
        assertEquals(HttpStatus.CONFLICT, statusOf(() -> service.deleteByAdmin(2L, admin)));
        assertNull(user.getDeletedAt());
    }
}
