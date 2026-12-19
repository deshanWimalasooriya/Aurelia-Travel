package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Room management: ownership (NS-04), input checks and sanitising (NS-05), stock calendar, archiving. */
class RoomManagementTest {

    private final HotelRepository hotels = mock(HotelRepository.class);
    private final RoomRepository rooms = mock(RoomRepository.class);
    private final RoomImageRepository images = mock(RoomImageRepository.class);
    private final RoomAvailabilityRepository calendar = mock(RoomAvailabilityRepository.class);
    private final BookingRepository bookings = mock(BookingRepository.class);
    private RoomService service;
    private Room room;

    private final AuthUserPrincipal owner = new AuthUserPrincipal(50L, "o@example.com", "HOTEL_MANAGER", "O", "O");
    private final AuthUserPrincipal otherManager = new AuthUserPrincipal(51L, "x@example.com", "HOTEL_MANAGER", "X", "X");
    private final AuthUserPrincipal admin = new AuthUserPrincipal(1L, "a@example.com", "ADMIN", "A", "A");

    @BeforeEach
    void setUp() {
        HotelService hotelService = new HotelService(
                hotels, mock(HotelImageRepository.class), rooms, calendar, mock(AmenityRepository.class));
        service = new RoomService(hotels, rooms, images, calendar, bookings, hotelService, ImageUrlPolicy.defaults());
        Hotel hotel = new Hotel();
        hotel.setId(1L);
        hotel.setManagerId(50L);
        when(hotels.findById(1L)).thenReturn(Optional.of(hotel));
        room = new Room();
        room.setId(9L);
        room.setHotelId(1L);
        room.setName("Suite");
        room.setPricePerNight(new BigDecimal("100.00"));
        room.setTotalQuantity(5);
        when(rooms.findById(9L)).thenReturn(Optional.of(room));
        when(rooms.save(any(Room.class))).thenAnswer(inv -> {
            Room r = inv.getArgument(0);
            if (r.getId() == null) r.setId(99L);
            return r;
        });
    }

    private static Map<String, Object> req(Object... pairs) {
        Map<String, Object> m = new HashMap<>(Map.of("title", "Tea Suite", "base_price_per_night", 185));
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return m;
    }

    private static int status(Executable call) {
        return assertThrows(ResponseStatusException.class, call).getStatusCode().value();
    }

    private static RoomAvailability night(int daysAhead, int free) {
        RoomAvailability a = new RoomAvailability();
        a.setRoomId(9L);
        a.setAvailableDate(LocalDate.now().plusDays(daysAhead));
        a.setAvailableQuantity(free);
        return a;
    }

    @Test
    void onlyTheOwnerOrAnAdminCanManageRooms() {
        assertEquals(403, status(() -> service.createRoom(1L, req(), otherManager)));
        assertEquals(403, status(() -> service.updateRoom(9L, req(), otherManager)));
        assertEquals(403, status(() -> service.deleteRoom(9L, otherManager)));
        assertEquals(403, status(() -> service.listManagedRooms(1L, otherManager)));
        assertEquals(403, status(() -> service.createRoom(1L, req(), null)));
        verify(rooms, never()).save(any());

        assertNotNull(service.createRoom(1L, req(), owner));
        assertNotNull(service.updateRoom(9L, req(), admin));
    }

    @Test
    void createStoresTheFormFieldsAndSeedsTheCalendar() {
        Map<String, Object> saved = service.createRoom(1L, req("max_adults", 2, "max_children", 1, "total_quantity", 4,
                "view_type", "Ocean View", "has_breakfast", 1, "is_refundable", 0,
                "custom_features", "Plunge pool, , Soundproof", "room_amenities", List.of("Safe")), owner);

        assertEquals("Tea Suite", saved.get("title"));
        assertEquals(new BigDecimal("185.00"), saved.get("base_price_per_night"));
        assertEquals(3, saved.get("max_guests"));
        assertEquals(2, saved.get("max_adults"));
        assertEquals(1, saved.get("max_children"));
        assertEquals("Ocean View", saved.get("view_type"));
        assertEquals(true, saved.get("has_breakfast"));
        assertEquals(false, saved.get("is_refundable"));
        assertEquals(List.of("Plunge pool", "Soundproof"), saved.get("custom_features"));
        assertEquals(List.of(), saved.get("images"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<RoomAvailability>> slots = ArgumentCaptor.forClass(List.class);
        verify(calendar).saveAll(slots.capture());
        assertEquals(60, slots.getValue().size());
        assertTrue(slots.getValue().stream().allMatch(s -> s.getAvailableQuantity() == 4));
    }

    @Test
    void badValuesAreRejected() {
        for (Object[] bad : new Object[][]{
                {"title", " "}, {"title", null}, {"base_price_per_night", null}, {"base_price_per_night", "-5"},
                {"base_price_per_night", "0.001"}, {"base_price_per_night", "1e-900000000"}, {"base_price_per_night", "abc"},
                {"total_quantity", 0}, {"total_quantity", 100000}, {"max_adults", 0}, {"max_children", -1},
                {"size_sqm", "x"}, {"view_type", "v".repeat(81)}, {"room_amenities", List.of("a".repeat(101))}}) {
            assertEquals(400, status(() -> service.createRoom(1L, req(bad), owner)), Arrays.toString(bad));
        }
    }

    @Test
    void descriptionLosesScriptsButKeepsFormatting() {
        Object saved = service.createRoom(1L, req("description",
                "<b>Sea view</b><script>steal()</script><img src=x onerror=alert(1)><a href=\"javascript:alert(1)\">x</a>"), owner)
                .get("description");
        String d = String.valueOf(saved).toLowerCase();
        assertTrue(d.contains("<b>sea view</b>"));
        assertFalse(d.contains("<script") || d.contains("onerror") || d.contains("javascript:"));
    }

    @Test
    void hidingARoomChangesNothingElse() {
        service.updateRoom(9L, Map.of("is_active", false), owner);
        assertFalse(room.getIsActive());
        assertEquals("Suite", room.getName());
        verifyNoInteractions(images, calendar);
    }

    @Test
    void aRoomCannotBeMovedToAnotherHotel() {
        service.updateRoom(9L, req("hotel_id", 2), owner);
        assertEquals(1L, room.getHotelId());
    }

    @Test
    void stockChangesMoveTheFreeCountAndNeverDropBookedRooms() {
        RoomAvailability free = night(1, 5);
        RoomAvailability twoBooked = night(2, 3);
        when(calendar.findAndLockFrom(eq(9L), any())).thenReturn(List.of(free, twoBooked));

        service.updateRoom(9L, Map.of("total_quantity", 8), owner);
        assertEquals(8, free.getAvailableQuantity());
        assertEquals(6, twoBooked.getAvailableQuantity());

        assertEquals(409, status(() -> service.updateRoom(9L, Map.of("total_quantity", 1), owner)));
    }

    @Test
    void photosAreReplacedCoverFirstAndMustComeFromAllowedHosts() {
        String a = "https://images.unsplash.com/a.jpg";
        String b = "https://images.unsplash.com/b.jpg";
        service.updateRoom(9L, Map.of("images", List.of(Map.of("url", a), Map.of("url", b, "isPrimary", true))), owner);
        ArgumentCaptor<RoomImage> saved = ArgumentCaptor.forClass(RoomImage.class);
        verify(images).deleteByRoomId(9L);
        verify(images, times(2)).save(saved.capture());
        assertEquals(List.of(b, a), saved.getAllValues().stream().map(RoomImage::getImageUrl).toList());

        assertEquals(400, status(() -> service.updateRoom(9L,
                Map.of("images", List.of(Map.of("url", "https://tracker.example/x.gif"))), owner)));
        verify(images, times(1)).deleteByRoomId(9L);
    }

    @Test
    void deleteArchivesTheRoomUnlessGuestsAreStillComing() {
        when(bookings.existsByRoomIdAndStatusInAndCheckOutAfter(eq(9L), anyCollection(), any())).thenReturn(true, false);
        assertEquals(409, status(() -> service.deleteRoom(9L, owner)));
        assertNull(room.getDeletedAt());

        service.deleteRoom(9L, owner);
        assertNotNull(room.getDeletedAt());
        assertFalse(room.getIsActive());
        verify(rooms, never()).delete(any());
        assertEquals(404, status(() -> service.updateRoom(9L, Map.of("is_active", true), owner)));
    }
}
