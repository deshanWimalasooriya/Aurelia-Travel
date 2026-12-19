package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Regression tests for NS-01 (confirm), NS-13 (holds and limits), NS-14 (status rules), NS-27. */
class BookingSecurityTest {

    private BookingRepository bookingRepository;
    private HotelRepository hotelRepository;
    private RoomRepository roomRepository;
    private RoomAvailabilityRepository availabilityRepository;
    private PaymentTransactionRepository paymentRepository;
    private NotificationRepository notificationRepository;
    private BookingService service;

    private final AuthUserPrincipal traveller = new AuthUserPrincipal(7L, "t@example.com", "USER", "T", "T");
    private final AuthUserPrincipal stranger = new AuthUserPrincipal(8L, "s@example.com", "USER", "S", "S");
    private final AuthUserPrincipal hotelManager = new AuthUserPrincipal(50L, "m@example.com", "HOTEL_MANAGER", "M", "M");
    private final AuthUserPrincipal otherManager = new AuthUserPrincipal(51L, "o@example.com", "HOTEL_MANAGER", "O", "O");

    private Hotel hotel;
    private Room room;
    private PaymentTransaction tx;
    private final LocalDate checkIn = LocalDate.now().plusDays(10);
    private final LocalDate checkOut = checkIn.plusDays(2);
    private List<RoomAvailability> slots;

    @BeforeEach
    void setUp() {
        bookingRepository = mock(BookingRepository.class);
        hotelRepository = mock(HotelRepository.class);
        roomRepository = mock(RoomRepository.class);
        availabilityRepository = mock(RoomAvailabilityRepository.class);
        paymentRepository = mock(PaymentTransactionRepository.class);
        notificationRepository = mock(NotificationRepository.class);
        service = new BookingService(bookingRepository, hotelRepository, roomRepository, availabilityRepository,
                paymentRepository, notificationRepository);

        hotel = new Hotel();
        hotel.setId(1L);
        hotel.setManagerId(50L);
        hotel.setName("Test Hotel");
        hotel.setStatus("approved");
        hotel.setIsActive(true);
        hotel.setCommissionRate(new BigDecimal("10.00"));
        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel));

        room = new Room();
        room.setId(10L);
        room.setHotelId(1L);
        room.setName("Suite");
        room.setPricePerNight(new BigDecimal("100.00"));
        room.setTotalQuantity(5);
        room.setMaxGuests(2);
        room.setIsActive(true);
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));

        slots = new ArrayList<>();
        for (LocalDate d = checkIn; d.isBefore(checkOut); d = d.plusDays(1)) {
            RoomAvailability ra = new RoomAvailability();
            ra.setRoomId(10L);
            ra.setAvailableDate(d);
            ra.setAvailableQuantity(5);
            slots.add(ra);
            when(availabilityRepository.findByRoomIdAndAvailableDate(10L, d)).thenReturn(Optional.of(ra));
        }
        when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(slots);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            if (b.getId() == null) b.setId(500L);
            return b;
        });

        tx = new PaymentTransaction();
        tx.setStatus("pending");
        when(paymentRepository.findByBookingId(500L)).thenReturn(List.of(tx));
    }

    private Booking pendingBooking(Long userId, String guestTokenHash) {
        Booking b = new Booking();
        b.setId(500L);
        b.setUserId(userId);
        b.setHotelId(1L);
        b.setRoomId(10L);
        b.setCheckIn(checkIn);
        b.setCheckOut(checkOut);
        b.setRoomCount(1);
        b.setStatus("pending");
        b.setGuestTokenHash(guestTokenHash);
        when(bookingRepository.findById(500L)).thenReturn(Optional.of(b));
        when(bookingRepository.findAndLockById(500L)).thenReturn(Optional.of(b));
        return b;
    }

    private Map<String, Object> bookingRequest(Object... extra) {
        Map<String, Object> m = new HashMap<>(Map.of(
                "hotel_id", 1, "room_id", 10, "check_in", checkIn.toString(), "check_out", checkOut.toString(),
                "guests", 2, "room_count", 1));
        for (int i = 0; i < extra.length; i += 2) m.put((String) extra[i], extra[i + 1]);
        return m;
    }

    private static int status(ResponseStatusException ex) {
        return ex.getStatusCode().value();
    }

    // ---------------------------------------------------------------- NS-01 confirm

    @Test
    void anonymousCannotConfirmWithoutGuestToken() {
        Booking b = pendingBooking(null, BookingService.sha256Hex("real-token"));
        var ex = assertThrows(ResponseStatusException.class, () -> service.confirmBooking(500L, null, null));
        assertEquals(404, status(ex));
        assertEquals("pending", b.getStatus());
        assertEquals("pending", tx.getStatus());
    }

    @Test
    void anonymousCannotConfirmWithWrongGuestToken() {
        Booking b = pendingBooking(null, BookingService.sha256Hex("real-token"));
        assertThrows(ResponseStatusException.class,
                () -> service.confirmBooking(500L, Map.of("guest_token", "guess"), null));
        assertEquals("pending", b.getStatus());
    }

    @Test
    void guestTokenCannotConfirmAnAccountBooking() {
        Booking b = pendingBooking(7L, BookingService.sha256Hex("tok"));
        assertThrows(ResponseStatusException.class,
                () -> service.confirmBooking(500L, Map.of("guest_token", "tok"), null));
        assertEquals("pending", b.getStatus());
    }

    @Test
    void anotherUserCannotConfirmSomeoneElsesBooking() {
        Booking b = pendingBooking(7L, null);
        var ex = assertThrows(ResponseStatusException.class, () -> service.confirmBooking(500L, null, stranger));
        assertEquals(404, status(ex));
        assertEquals("pending", b.getStatus());
    }

    @Test
    void guestWithTokenConfirmsButPaymentIsNotMarkedReceived() {
        Booking b = pendingBooking(null, BookingService.sha256Hex("real-token"));
        service.confirmBooking(500L, Map.of("guest_token", "real-token"), null);
        assertEquals("confirmed", b.getStatus());
        assertEquals("pending", tx.getStatus(), "no payment provider proved a payment");
    }

    @Test
    void ownerAndHotelManagerCanConfirm() {
        Booking b = pendingBooking(7L, null);
        service.confirmBooking(500L, null, traveller);
        assertEquals("confirmed", b.getStatus());

        Booking b2 = pendingBooking(7L, null);
        service.confirmBooking(500L, null, hotelManager);
        assertEquals("confirmed", b2.getStatus());
        assertEquals("pending", tx.getStatus());
    }

    @Test
    void onlyPendingBookingsCanBeConfirmed() {
        Booking b = pendingBooking(7L, null);
        b.setStatus("cancelled");
        var ex = assertThrows(ResponseStatusException.class, () -> service.confirmBooking(500L, null, traveller));
        assertEquals(409, status(ex));
        assertEquals("cancelled", b.getStatus());
    }

    @Test
    void expiredHoldCannotBeConfirmed() {
        Booking b = pendingBooking(7L, null);
        b.setCreatedAt(Instant.now().minus(BookingService.PENDING_HOLD).minusSeconds(60));
        var ex = assertThrows(ResponseStatusException.class, () -> service.confirmBooking(500L, null, traveller));
        assertEquals(409, status(ex));
    }

    // ---------------------------------------------------------------- creation rules

    @Test
    void guestBookingReturnsTokenAndStoresOnlyItsHash() {
        Map<String, Object> out = service.createBooking(
                bookingRequest("guest_email", "g@example.com", "guest_first_name", "Gina"), null);
        String token = (String) out.get("guestToken");
        assertNotNull(token);
        assertTrue(token.length() >= 40, "token must be long and random");
        verify(bookingRepository).save(argThat(b ->
                BookingService.sha256Hex(token).equals(b.getGuestTokenHash()) && !token.equals(b.getGuestTokenHash())));
    }

    @Test
    void accountBookingHasNoGuestToken() {
        Map<String, Object> out = service.createBooking(bookingRequest(), traveller);
        assertFalse(out.containsKey("guestToken"));
    }

    @Test
    void guestBookingNeedsContactDetails() {
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> service.createBooking(bookingRequest(), null))));
    }

    @Test
    void cannotBookUnapprovedOrInactiveHotel() {
        hotel.setStatus("pending");
        assertEquals(404, status(assertThrows(ResponseStatusException.class,
                () -> service.createBooking(bookingRequest(), traveller))));
        hotel.setStatus("approved");
        hotel.setIsActive(false);
        assertEquals(404, status(assertThrows(ResponseStatusException.class,
                () -> service.createBooking(bookingRequest(), traveller))));
    }

    @Test
    void cannotBookInactiveRoom() {
        room.setIsActive(false);
        assertEquals(404, status(assertThrows(ResponseStatusException.class,
                () -> service.createBooking(bookingRequest(), traveller))));
    }

    @Test
    void occupancyAndRoomCountAreLimited() {
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> service.createBooking(bookingRequest("guests", 3), traveller))), "2 per room, 1 room");
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> service.createBooking(bookingRequest("room_count", 11, "guests", 1), traveller))));
    }

    @Test
    void unknownPaymentMethodIsRejected() {
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> service.createBooking(bookingRequest("payment_method", "free"), traveller))));
    }

    @Test
    void bookingReferenceIsLongAndRandom() {
        Map<String, Object> out = service.createBooking(bookingRequest(), traveller);
        assertTrue(String.valueOf(out.get("bookingReference")).matches("BKG-[A-Z2-9]{10}"));
    }

    // ---------------------------------------------------------------- NS-14 status rules

    @Test
    void unknownStatusIsRejected() {
        pendingBooking(7L, null);
        assertEquals(400, status(assertThrows(ResponseStatusException.class,
                () -> service.updateStatus(500L, "paid-in-full", hotelManager))));
    }

    @Test
    void cancelledBookingCannotBeRevivedWithoutStock() {
        Booking b = pendingBooking(7L, null);
        b.setStatus("cancelled");
        assertEquals(409, status(assertThrows(ResponseStatusException.class,
                () -> service.updateStatus(500L, "confirmed", hotelManager))));
        verify(availabilityRepository, never()).saveAll(any());
    }

    @Test
    void otherHotelsManagerCannotChangeStatus() {
        pendingBooking(7L, null);
        assertEquals(403, status(assertThrows(ResponseStatusException.class,
                () -> service.updateStatus(500L, "confirmed", otherManager))));
    }

    @Test
    void cancellingKeepsTheBookingAndReturnsRooms() {
        Booking b = pendingBooking(7L, null);
        b.setStatus("confirmed");
        b.setRoomCount(2);
        service.cancelBooking(500L, traveller);
        assertEquals("cancelled", b.getStatus());
        verify(bookingRepository, never()).deleteById(any());
        verify(bookingRepository, never()).delete(any());
        assertTrue(slots.stream().allMatch(s -> s.getAvailableQuantity() == 7));
    }

    @Test
    void travellerCannotCancelOnOrAfterCheckInButHotelCan() {
        Booking b = pendingBooking(7L, null);
        b.setStatus("confirmed");
        b.setCheckIn(LocalDate.now());
        assertEquals(409, status(assertThrows(ResponseStatusException.class, () -> service.cancelBooking(500L, traveller))));
        when(availabilityRepository.findAndLockForStay(any(), any(), any())).thenReturn(List.of());
        service.cancelBooking(500L, hotelManager);
        assertEquals("cancelled", b.getStatus());
    }

    @Test
    void guestCanCancelUntilTheHotelsWindowCloses() {
        // Check-in is in 10 days.
        Booking b = pendingBooking(7L, null);
        b.setStatus("confirmed");
        hotel.setCancellationPolicyHours(12 * 24);
        assertEquals(409, status(assertThrows(ResponseStatusException.class, () -> service.cancelBooking(500L, traveller))));
        assertEquals("confirmed", b.getStatus());
        verify(availabilityRepository, never()).saveAll(any());
        assertEquals(false, service.getById(500L, traveller).get("can_cancel"));

        hotel.setCancellationPolicyHours(8 * 24);
        assertEquals(true, service.getById(500L, traveller).get("can_cancel"));
        service.cancelBooking(500L, traveller);
        assertEquals("cancelled", b.getStatus());
        assertEquals(false, service.getById(500L, traveller).get("can_cancel"));
    }

    @Test
    void deadlineIsCountedBackFromCheckInTimeInSriLanka() {
        hotel.setCheckInTime("15:30");
        hotel.setCancellationPolicyHours(48);
        LocalDate day = LocalDate.of(2027, 3, 10);
        assertEquals(Instant.parse("2027-03-08T10:00:00Z"), BookingService.cancelDeadline(day, hotel));
        hotel.setCancellationPolicyHours(0);
        assertEquals(Instant.parse("2027-03-10T10:00:00Z"), BookingService.cancelDeadline(day, hotel));
    }

    @Test
    void changingTheHotelPolicyDoesNotChangeExistingBookings() {
        hotel.setCancellationPolicyHours(24);
        Object promised = ((Map<?, ?>) service.createBooking(bookingRequest(), traveller).get("data")).get("cancel_until");
        assertEquals(BookingService.cancelDeadline(checkIn, hotel), promised);

        Booking b = pendingBooking(7L, null);
        b.setStatus("confirmed");
        b.setCancelUntil((Instant) promised);
        hotel.setCancellationPolicyHours(720);
        service.cancelBooking(500L, traveller);
        assertEquals("cancelled", b.getStatus());
    }

    @Test
    void unconfirmedHoldCanBeDroppedEvenAfterTheDeadline() {
        Booking b = pendingBooking(7L, null);
        b.setCancelUntil(Instant.now().minusSeconds(60));
        service.cancelBooking(500L, traveller);
        assertEquals("cancelled", b.getStatus());
    }

    @Test
    void cancellingTwiceReturnsRoomsAndNotifiesOnce() {
        pendingBooking(7L, null).setStatus("confirmed");
        service.cancelBooking(500L, traveller);
        service.cancelBooking(500L, traveller);
        assertTrue(slots.stream().allMatch(s -> s.getAvailableQuantity() == 6));
        assertEquals("cancelled", tx.getStatus());
        verify(notificationRepository, times(1)).save(argThat(n -> n.getUserId().equals(50L)));
        verifyNoMoreInteractions(notificationRepository);
    }

    @Test
    void hotelCancellingTellsTheGuest() {
        pendingBooking(7L, null).setStatus("confirmed");
        service.updateStatus(500L, "cancelled", hotelManager);
        verify(notificationRepository, times(1)).save(argThat(n -> n.getUserId().equals(7L)));
        verifyNoMoreInteractions(notificationRepository);
    }

    @Test
    void receivedPaymentIsKeptAndFlaggedForRefund() {
        tx.setStatus("succeeded");
        pendingBooking(7L, null).setStatus("confirmed");
        service.cancelBooking(500L, traveller);
        assertEquals("succeeded", tx.getStatus());
        verify(notificationRepository).save(argThat(n -> n.getMessage().contains("refund is due")));
    }

    @Test
    void completedBookingCannotBeCancelled() {
        pendingBooking(7L, null).setStatus("completed");
        assertEquals(409, status(assertThrows(ResponseStatusException.class, () -> service.cancelBooking(500L, traveller))));
    }

    @Test
    void strangerCannotCancel() {
        pendingBooking(7L, null);
        assertEquals(403, status(assertThrows(ResponseStatusException.class, () -> service.cancelBooking(500L, stranger))));
    }

    // ---------------------------------------------------------------- NS-13 expiry

    @Test
    void staleHoldsExpireAndReturnRooms() {
        Booking stale = pendingBooking(7L, null);
        when(bookingRepository.findByStatusAndCreatedAtBefore(eq("pending"), any())).thenReturn(List.of(stale));

        assertEquals(1, service.expireStaleBookings(Instant.now()));
        assertEquals("expired", stale.getStatus());
        assertTrue(slots.stream().allMatch(s -> s.getAvailableQuantity() == 6));
    }

    // ---------------------------------------------------------------- guest directory

    private Booking stay(long id, Long userId, String email, String status, String price, int daysFromNow) {
        Booking b = new Booking();
        b.setId(id);
        b.setUserId(userId);
        b.setHotelId(1L);
        b.setGuestFirstName("Guest" + id);
        b.setGuestEmail(email);
        b.setStatus(status);
        b.setTotalPrice(new BigDecimal(price));
        b.setCheckIn(LocalDate.now().plusDays(daysFromNow));
        return b;
    }

    @Test
    void guestDirectoryGroupsRealStaysOfTheManagersOwnHotels() {
        when(hotelRepository.findByManagerIdOrderByCreatedAtDesc(50L)).thenReturn(List.of(hotel));
        when(bookingRepository.findByHotelIdInOrderByCreatedAtDesc(List.of(1L))).thenReturn(List.of(
                stay(6, 7L, "new@example.com", "confirmed", "100.00", 5),
                stay(5, 7L, "old@example.com", "completed", "250.00", -20),
                stay(4, null, "Walk@Example.com", "completed", "80.00", -3),
                stay(3, null, "walk@example.com ", "completed", "20.00", -9),
                stay(2, 8L, "never@example.com", "cancelled", "999.00", 4),
                stay(1, 9L, "hold@example.com", "pending", "999.00", 4)));

        List<Map<String, Object>> guests = service.managerGuests(hotelManager);

        assertEquals(2, guests.size());
        Map<String, Object> first = guests.get(0);
        assertEquals("new@example.com", first.get("email"));
        assertEquals(2, first.get("total_bookings"));
        assertEquals(new BigDecimal("350.00"), first.get("total_spent"));
        assertEquals(LocalDate.now().minusDays(20), first.get("last_visit"));
        assertEquals(LocalDate.now().plusDays(5), first.get("next_visit"));
        assertEquals(2, guests.get(1).get("total_bookings"));
        assertNull(guests.get(1).get("next_visit"));
    }

    @Test
    void managerWithoutHotelsSeesNoGuests() {
        assertTrue(service.managerGuests(otherManager).isEmpty());
        verify(bookingRepository, never()).findByHotelIdInOrderByCreatedAtDesc(any());
    }
}
