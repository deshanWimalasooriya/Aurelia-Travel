package com.aureliatravel.backend.service;

import com.aureliatravel.backend.controller.ChatController;
import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Regression tests for NS-04/05 (rooms), NS-07 (chat), NS-24 (hotel visibility), NS-29 (notifications). */
class HotelRoomAndMessagingSecurityTest {

    private HotelRepository hotelRepository;
    private RoomRepository roomRepository;
    private HotelService hotelService;
    private Hotel hotel;

    private final AuthUserPrincipal owner = new AuthUserPrincipal(50L, "o@example.com", "HOTEL_MANAGER", "O", "O");
    private final AuthUserPrincipal otherManager = new AuthUserPrincipal(51L, "x@example.com", "HOTEL_MANAGER", "X", "X");
    private final AuthUserPrincipal admin = new AuthUserPrincipal(1L, "a@example.com", "ADMIN", "A", "A");
    private final AuthUserPrincipal traveller = new AuthUserPrincipal(7L, "t@example.com", "USER", "T", "T");

    @BeforeEach
    void setUp() {
        hotelRepository = mock(HotelRepository.class);
        roomRepository = mock(RoomRepository.class);
        hotelService = new HotelService(hotelRepository, mock(HotelImageRepository.class), roomRepository,
                mock(RoomAvailabilityRepository.class), mock(AmenityRepository.class));
        hotel = new Hotel();
        hotel.setId(1L);
        hotel.setManagerId(50L);
        hotel.setStatus("approved");
        hotel.setIsActive(true);
        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel));
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> {
            Room r = inv.getArgument(0);
            r.setId(99L);
            return r;
        });
    }

    private static int status(ResponseStatusException ex) {
        return ex.getStatusCode().value();
    }

    // ---------------------------------------------------------------- NS-04 / NS-05

    @Test
    void managerCannotAddRoomsToSomeoneElsesHotel() {
        var ex = assertThrows(ResponseStatusException.class,
                () -> hotelService.createRoom(1L, Map.of("name", "Injected"), otherManager));
        assertEquals(403, status(ex));
        verify(roomRepository, never()).save(any());
    }

    @Test
    void ownerAndAdminCanAddRooms() {
        assertNotNull(hotelService.createRoom(1L, Map.of("name", "Suite"), owner));
        assertNotNull(hotelService.createRoom(1L, Map.of("name", "Suite"), admin));
    }

    @Test
    void roomDescriptionLosesScriptsButKeepsFormatting() {
        Room r = hotelService.createRoom(1L, Map.of(
                "name", "Suite",
                "description", "<b>Sea view</b><script>steal()</script><img src=x onerror=alert(1)><a href=\"javascript:alert(1)\">x</a>"
        ), owner);
        String d = r.getDescription();
        assertTrue(d.contains("<b>Sea view</b>"));
        assertFalse(d.toLowerCase().contains("<script"));
        assertFalse(d.toLowerCase().contains("onerror"));
        assertFalse(d.toLowerCase().contains("javascript:"));
    }

    @Test
    void roomNumbersAreRangeChecked() {
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> hotelService.createRoom(1L, Map.of("price_per_night", "-5"), owner))));
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> hotelService.createRoom(1L, Map.of("total_quantity", 100000), owner))));
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> hotelService.createRoom(1L, Map.of("max_guests", 0), owner))));
    }

    // ---------------------------------------------------------------- NS-24

    @Test
    void pendingHotelIsHiddenFromPublicButVisibleToOwnerAndAdmin() {
        hotel.setStatus("pending");
        assertEquals(404, status(assertThrows(ResponseStatusException.class, () -> hotelService.getHotelDetails(1L, null))));
        assertEquals(404, status(assertThrows(ResponseStatusException.class, () -> hotelService.getHotelDetails(1L, traveller))));
        assertEquals(404, status(assertThrows(ResponseStatusException.class, () -> hotelService.getRoomsByHotel(1L, null))));
        assertNotNull(hotelService.getHotelDetails(1L, owner));
        assertNotNull(hotelService.getHotelDetails(1L, admin));
    }

    @Test
    void approvedHotelIsPublic() {
        assertNotNull(hotelService.getHotelDetails(1L, null));
    }

    @Test
    void adminModerationAcceptsOnlyKnownStatuses() {
        hotel.setStatus("pending");
        hotelService.updateHotelStatus(1L, "Approved");
        assertEquals("approved", hotel.getStatus());
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> hotelService.updateHotelStatus(1L, "featured"))));
    }

    @Test
    void updateHotelWithoutPrincipalIsRefused() {
        assertEquals(403, status(assertThrows(ResponseStatusException.class,
                () -> hotelService.updateHotel(1L, Map.of("name", "x"), null))));
    }

    // ---------------------------------------------------------------- NS-07 chat

    private ChatMessageRepository chatRepository;
    private ChatController chat() {
        chatRepository = mock(ChatMessageRepository.class);
        when(chatRepository.save(any(ChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));
        GovernanceService governance = governance(chatRepository, mock(NotificationRepository.class));
        return new ChatController(governance, chatRepository, mock(UserRepository.class));
    }

    private GovernanceService governance(ChatMessageRepository chats, NotificationRepository notifications) {
        return new GovernanceService(mock(ReviewRepository.class), mock(WishlistRepository.class), notifications,
                mock(CommissionPaymentRepository.class), mock(PlatformSettingRepository.class),
                mock(ComplaintSuggestionRepository.class), mock(ContactMessageRepository.class), chats,
                mock(ActivityLogRepository.class), mock(UserRepository.class), mock(HotelRepository.class),
                mock(BookingRepository.class));
    }

    @Test
    void userCannotReadAnotherUsersChat() {
        ChatController c = chat();
        assertEquals(403, status(assertThrows(ResponseStatusException.class, () -> c.history(99L, traveller))));
        verify(chatRepository, never()).findByUserIdOrderByCreatedAtAsc(99L);
        assertNotNull(c.history(7L, traveller));
        assertNotNull(c.history(99L, admin));
    }

    @Test
    void userCannotPostIntoAnotherUsersThread() {
        ChatController c = chat();
        c.send(Map.of("user_id", 99, "message", "hi"), traveller);
        verify(chatRepository).save(argThat(m -> m.getUserId().equals(7L) && "user".equals(m.getSender())));
    }

    @Test
    void adminRepliesIntoTheChosenThread() {
        ChatController c = chat();
        c.send(Map.of("user_id", 99, "message", "hello"), admin);
        verify(chatRepository).save(argThat(m -> m.getUserId().equals(99L) && "admin".equals(m.getSender())));
    }

    @Test
    void openingAThreadMarksOnlyTheOtherSidesMessagesRead() {
        ChatController c = chat();
        c.history(99L, admin);
        verify(chatRepository).markUserMessagesRead(99L);
        c.myHistory(traveller);
        verify(chatRepository).markRepliesRead(7L);
        assertThrows(ResponseStatusException.class, () -> c.history(99L, traveller));
        verifyNoMoreInteractionsOnReadState();
    }

    private void verifyNoMoreInteractionsOnReadState() {
        verify(chatRepository, times(1)).markUserMessagesRead(anyLong());
        verify(chatRepository, times(1)).markRepliesRead(anyLong());
    }

    @Test
    void activeConversationsCountUnreadUserMessages() {
        ChatController c = chat();
        ChatMessage fromUser = new ChatMessage();
        fromUser.setUserId(7L);
        fromUser.setMessage("hello");
        ChatMessage fromAdmin = new ChatMessage();
        fromAdmin.setUserId(7L);
        fromAdmin.setSender("admin");
        fromAdmin.setMessage("hi");
        when(chatRepository.findAll()).thenReturn(new java.util.ArrayList<>(List.of(fromUser, fromAdmin)));

        Map<?, ?> row = (Map<?, ?>) ((List<?>) c.activeConversations().get("data")).get(0);
        assertEquals(1, row.get("unread_count"));
        assertNotNull(row.get("created_at"));
        assertNotNull(row.get("message"));
    }

    @Test
    void emptyOrHugeMessagesAreRejected() {
        ChatController c = chat();
        assertThrows(ResponseStatusException.class, () -> c.send(Map.of("message", "  "), traveller));
        assertThrows(ResponseStatusException.class, () -> c.send(Map.of("message", "x".repeat(2001)), traveller));
    }

    // ---------------------------------------------------------------- NS-29 notifications

    @Test
    void userCannotMarkAnotherUsersNotification() {
        NotificationRepository notifications = mock(NotificationRepository.class);
        Notification n = new Notification();
        n.setUserId(99L);
        n.setIsRead(false);
        when(notifications.findById(5L)).thenReturn(Optional.of(n));
        GovernanceService g = governance(mock(ChatMessageRepository.class), notifications);

        assertEquals(404, status(assertThrows(ResponseStatusException.class, () -> g.markNotificationRead(5L, traveller))));
        assertFalse(n.getIsRead());

        g.markNotificationRead(5L, new AuthUserPrincipal(99L, "o@example.com", "USER", "", ""));
        assertTrue(n.getIsRead());
    }

    @Test
    void managerListingIsLimitedToOwnHotels() {
        when(hotelRepository.findByManagerIdOrderByCreatedAtDesc(anyLong())).thenReturn(List.of());
        var controller = new com.aureliatravel.backend.controller.HotelController(hotelService);
        assertEquals(403, status(assertThrows(ResponseStatusException.class, () -> controller.hotelsByManager(50L, otherManager))));
        assertNotNull(controller.hotelsByManager(50L, owner));
        assertNotNull(controller.hotelsByManager(50L, admin));
    }
}
