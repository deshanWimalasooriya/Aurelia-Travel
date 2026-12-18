package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Admin role and status changes: the approved replacement for choosing a role at sign-up (NS-03, NS-10). */
class AdminUserManagementTest {

    private UserRepository userRepository;
    private GovernanceService governance;
    private final AuthUserPrincipal admin = new AuthUserPrincipal(1L, "admin@example.com", "ADMIN", "", "");
    private User target;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        governance = new GovernanceService(
                mock(ReviewRepository.class), mock(WishlistRepository.class), mock(NotificationRepository.class),
                mock(CommissionPaymentRepository.class), mock(PlatformSettingRepository.class),
                mock(ComplaintSuggestionRepository.class), mock(ContactMessageRepository.class),
                mock(ChatMessageRepository.class), mock(ActivityLogRepository.class), userRepository,
                mock(HotelRepository.class), mock(BookingRepository.class));
        target = new User();
        target.setId(2L);
        target.setRole("USER");
        target.setIsActive(true);
        when(userRepository.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(target));
    }

    @Test
    void adminCanPromoteAndSessionsAreRevoked() {
        governance.updateUserRole(2L, "hotel_manager", admin);
        assertEquals("HOTEL_MANAGER", target.getRole());
        assertEquals(1, target.getTokenVersion());
    }

    @Test
    void unknownRolesAreRejected() {
        assertThrows(ResponseStatusException.class, () -> governance.updateUserRole(2L, "SUPER_ADMIN", admin));
        assertThrows(ResponseStatusException.class, () -> governance.updateUserRole(2L, null, admin));
        assertEquals("USER", target.getRole());
    }

    @Test
    void adminCannotChangeOwnRoleOrSuspendSelf() {
        assertThrows(ResponseStatusException.class, () -> governance.updateUserRole(1L, "USER", admin));
        assertThrows(ResponseStatusException.class, () -> governance.updateUserStatus(1L, false, admin));
    }

    @Test
    void suspensionRevokesSessions() {
        governance.updateUserStatus(2L, false, admin);
        assertFalse(target.getIsActive());
        assertEquals(1, target.getTokenVersion());
    }
}
