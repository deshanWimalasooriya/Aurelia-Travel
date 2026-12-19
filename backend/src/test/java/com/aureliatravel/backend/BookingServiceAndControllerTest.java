package com.aureliatravel.backend;

import com.aureliatravel.backend.config.GlobalExceptionHandler;
import com.aureliatravel.backend.controller.BookingController;
import com.aureliatravel.backend.entity.Booking;
import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.Notification;
import com.aureliatravel.backend.entity.PaymentTransaction;
import com.aureliatravel.backend.entity.Room;
import com.aureliatravel.backend.entity.RoomAvailability;
import com.aureliatravel.backend.repository.BookingRepository;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.NotificationRepository;
import com.aureliatravel.backend.repository.PaymentTransactionRepository;
import com.aureliatravel.backend.repository.RoomAvailabilityRepository;
import com.aureliatravel.backend.repository.RoomRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.BookingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Isolated unit & MockMvc tests for the Hotel Booking System.
 * Verifies atomic lock handling, price/commission math, status restoration,
 * and reproduces audit-discovered security & validation defects without touching Supabase DB.
 */
@ExtendWith(MockitoExtension.class)
class BookingServiceAndControllerTest {

    @Mock private BookingRepository bookingRepository;
    @Mock private HotelRepository hotelRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private RoomAvailabilityRepository availabilityRepository;
    @Mock private PaymentTransactionRepository paymentTransactionRepository;
    @Mock private NotificationRepository notificationRepository;

    private BookingService bookingService;
    private MockMvc bookingMockMvc;

    private final AuthUserPrincipal travelerA =
            new AuthUserPrincipal(100L, "alice@aurelia.lk", "USER", "Alice", "Silva");
    private final AuthUserPrincipal travelerB =
            new AuthUserPrincipal(200L, "bob@aurelia.lk", "USER", "Bob", "Perera");

    @BeforeEach
    void setUp() {
        bookingService = new BookingService(
                bookingRepository,
                hotelRepository,
                roomRepository,
                availabilityRepository,
                paymentTransactionRepository,
                notificationRepository
        );
        BookingController controller = new BookingController(bookingService);
        bookingMockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(AuthUserPrincipal principal) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    private Hotel sampleHotel(Long id, Long managerId) {
        Hotel h = new Hotel();
        h.setId(id);
        h.setManagerId(managerId);
        h.setName("Fort Bazaar Heritage");
        h.setCity("Galle");
        h.setCommissionRate(new BigDecimal("10.00"));
        h.setStatus("approved");
        h.setIsActive(true);
        return h;
    }

    private Room sampleRoom(Long id, Long hotelId, BigDecimal price, int qty, int maxGuests) {
        Room r = new Room();
        r.setId(id);
        r.setHotelId(hotelId);
        r.setName("Ocean King Suite");
        r.setPricePerNight(price);
        r.setTotalQuantity(qty);
        r.setMaxGuests(maxGuests);
        r.setIsActive(true);
        return r;
    }

    private RoomAvailability slot(Long roomId, LocalDate date, int qty, BigDecimal override) {
        RoomAvailability ra = new RoomAvailability();
        ra.setRoomId(roomId);
        ra.setAvailableDate(date);
        ra.setAvailableQuantity(qty);
        ra.setPriceOverride(override);
        return ra;
    }

    @Test
    void createBooking_computesServerTotalWithPriceOverrideAndDecrementsLockedInventory() {
        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = checkIn.plusDays(2);
        Hotel hotel = sampleHotel(1L, 50L);
        Room room = sampleRoom(10L, 1L, new BigDecimal("120.00"), 5, 2);

        RoomAvailability day1 = slot(10L, checkIn, 5, null);
        RoomAvailability day2 = slot(10L, checkIn.plusDays(1), 5, new BigDecimal("180.00"));

        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn)).thenReturn(Optional.of(day1));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn.plusDays(1))).thenReturn(Optional.of(day2));
        when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(List.of(day1, day2));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(888L);
            return b;
        });

        Map<String, Object> req = new HashMap<>();
        req.put("hotel_id", 1L);
        req.put("room_id", 10L);
        req.put("check_in", checkIn.toString());
        req.put("check_out", checkOut.toString());
        req.put("guests", 2);
        req.put("room_count", 2);

        Map<String, Object> res = bookingService.createBooking(req, travelerA);

        assertEquals(true, res.get("success"));
        assertEquals(3, day1.getAvailableQuantity());
        assertEquals(3, day2.getAvailableQuantity());

        // (120 + 180) * 2 rooms = 600.00; commission 10% = 60.00
        ArgumentCaptor<Booking> bookingCaptor = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(bookingCaptor.capture());
        assertEquals(new BigDecimal("600.00"), bookingCaptor.getValue().getTotalPrice());
        assertEquals(new BigDecimal("60.00"), bookingCaptor.getValue().getCommission());
        verify(paymentTransactionRepository).save(any(PaymentTransaction.class));
        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void createBooking_rejectsInvertedDatesAndOver60Nights() {
        LocalDate tomorrow = LocalDate.now().plusDays(5);

        ResponseStatusException inverted = assertThrows(ResponseStatusException.class, () ->
                bookingService.createBooking(Map.of(
                        "hotel_id", 1L, "room_id", 10L,
                        "check_in", tomorrow.toString(),
                        "check_out", tomorrow.toString()
                ), travelerA));
        assertEquals(400, inverted.getStatusCode().value());

        ResponseStatusException tooLong = assertThrows(ResponseStatusException.class, () ->
                bookingService.createBooking(Map.of(
                        "hotel_id", 1L, "room_id", 10L,
                        "check_in", tomorrow.toString(),
                        "check_out", tomorrow.plusDays(61).toString()
                ), travelerA));
        assertEquals(400, tooLong.getStatusCode().value());
    }

    @Test
    void createBooking_rejectsRoomFromDifferentHotel() {
        LocalDate checkIn = LocalDate.now().plusDays(2);
        Hotel hotel1 = sampleHotel(1L, 50L);
        Room roomOfHotel2 = sampleRoom(99L, 2L, new BigDecimal("100.00"), 3, 2);

        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel1));
        when(roomRepository.findById(99L)).thenReturn(Optional.of(roomOfHotel2));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                bookingService.createBooking(Map.of(
                        "hotel_id", 1L, "room_id", 99L,
                        "check_in", checkIn.toString(),
                        "check_out", checkIn.plusDays(1).toString()
                ), travelerA));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    void createBooking_throws409ConflictWhenLockedInventoryInsufficient() {
        LocalDate checkIn = LocalDate.now().plusDays(4);
        LocalDate checkOut = checkIn.plusDays(1);
        Hotel hotel = sampleHotel(1L, 50L);
        Room room = sampleRoom(10L, 1L, new BigDecimal("100.00"), 2, 2);
        RoomAvailability soldOutSlot = slot(10L, checkIn, 0, null);

        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn)).thenReturn(Optional.of(soldOutSlot));
        when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(List.of(soldOutSlot));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                bookingService.createBooking(Map.of(
                        "hotel_id", 1L, "room_id", 10L,
                        "check_in", checkIn.toString(),
                        "check_out", checkOut.toString(),
                        "room_count", 1
                ), travelerA));
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    void updateStatusCancelled_restoresLockedRoomAvailability() {
        LocalDate checkIn = LocalDate.now().plusDays(7);
        LocalDate checkOut = checkIn.plusDays(2);
        Booking existing = new Booking();
        existing.setId(500L);
        existing.setRoomId(10L);
        existing.setHotelId(1L);
        existing.setCheckIn(checkIn);
        existing.setCheckOut(checkOut);
        existing.setRoomCount(2);
        existing.setStatus("confirmed");
        existing.setTotalPrice(new BigDecimal("200.00"));

        RoomAvailability s1 = slot(10L, checkIn, 1, null);
        RoomAvailability s2 = slot(10L, checkIn.plusDays(1), 0, null);

        when(bookingRepository.findAndLockById(500L)).thenReturn(Optional.of(existing));
        when(hotelRepository.findById(1L)).thenReturn(Optional.of(sampleHotel(1L, 50L)));
        when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(List.of(s1, s2));

        AuthUserPrincipal hotelManager = new AuthUserPrincipal(50L, "mgr@aurelia.lk", "HOTEL_MANAGER", "M", "G");
        Map<String, Object> res = bookingService.updateStatus(500L, "cancelled", hotelManager);
        assertEquals(true, res.get("success"));
        assertEquals("cancelled", existing.getStatus());
        assertEquals(3, s1.getAvailableQuantity());
        assertEquals(2, s2.getAvailableQuantity());
    }

    @Test
    void createBookingMockMvc_returnsBadRequestWhenHotelIdMissingLikeFrontendBug() throws Exception {
        authenticateAs(travelerA);
        bookingMockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"room_id\":10,\"check_in\":\"2027-06-01\",\"check_out\":\"2027-06-03\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Missing required field: hotel_id"));
    }

    @Test
    void createBookingMockMvc_acceptsCamelCaseIdsAndDerivesUserFromPrincipal() throws Exception {
        LocalDate checkIn = LocalDate.now().plusDays(14);
        LocalDate checkOut = checkIn.plusDays(2);
        Hotel hotel = sampleHotel(1L, 50L);
        Room room = sampleRoom(10L, 1L, new BigDecimal("140.00"), 5, 2);
        RoomAvailability d1 = slot(10L, checkIn, 5, null);
        RoomAvailability d2 = slot(10L, checkIn.plusDays(1), 5, null);

        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn)).thenReturn(Optional.of(d1));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn.plusDays(1))).thenReturn(Optional.of(d2));
        when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(List.of(d1, d2));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(950L);
            return b;
        });

        authenticateAs(travelerA);
        String payload = String.format(
                "{\"hotelId\":1,\"roomId\":10,\"checkIn\":\"%s\",\"checkOut\":\"%s\",\"roomCount\":1,\"adults\":2,\"children\":0}",
                checkIn, checkOut
        );

        bookingMockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.bookingId").value(950))
                .andExpect(jsonPath("$.data.user_id").value(travelerA.getId()))
                .andExpect(jsonPath("$.data.total_price").value(280.00));
    }

    @Test
    void createBookingMockMvc_acceptsSnakeCaseAndRoomTypeIdAndFlagsMissingRoomId() throws Exception {
        LocalDate checkIn = LocalDate.now().plusDays(20);
        LocalDate checkOut = checkIn.plusDays(1);
        Hotel hotel = sampleHotel(1L, 50L);
        Room room = sampleRoom(10L, 1L, new BigDecimal("110.00"), 3, 2);
        RoomAvailability d1 = slot(10L, checkIn, 3, null);

        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn)).thenReturn(Optional.of(d1));
        when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(List.of(d1));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(951L);
            return b;
        });

        authenticateAs(travelerA);
        String validSnakePayload = String.format(
                "{\"hotel_id\":1,\"roomTypeId\":10,\"check_in\":\"%s\",\"check_out\":\"%s\",\"room_count\":1}",
                checkIn, checkOut
        );
        bookingMockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validSnakePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.user_id").value(travelerA.getId()));

        bookingMockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hotel_id\":1,\"check_in\":\"" + checkIn + "\",\"check_out\":\"" + checkOut + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required field: room_id"));
    }

    // -------------------------------------------------------------------------
    // INTENTIONAL AUDIT BUG EXPOSURE TESTS (Documented in HOTEL_BOOKING_AUDIT_REPORT.md)
    // -------------------------------------------------------------------------

    @Test
    void auditBugExposure_CRIT01_serverMustIgnoreClientTotalPriceTampering() {
        LocalDate checkIn = LocalDate.now().plusDays(15);
        LocalDate checkOut = checkIn.plusDays(2);
        Hotel hotel = sampleHotel(1L, 50L);
        Room room = sampleRoom(10L, 1L, new BigDecimal("200.00"), 5, 2);
        RoomAvailability d1 = slot(10L, checkIn, 5, null);
        RoomAvailability d2 = slot(10L, checkIn.plusDays(1), 5, null);

        when(hotelRepository.findById(1L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn)).thenReturn(Optional.of(d1));
        when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn.plusDays(1))).thenReturn(Optional.of(d2));
        when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(List.of(d1, d2));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(901L);
            return b;
        });

        Map<String, Object> tamperedReq = new HashMap<>();
        tamperedReq.put("hotel_id", 1L);
        tamperedReq.put("room_id", 10L);
        tamperedReq.put("check_in", checkIn.toString());
        tamperedReq.put("check_out", checkOut.toString());
        tamperedReq.put("room_count", 1);
        tamperedReq.put("total_price", "0.01");

        bookingService.createBooking(tamperedReq, travelerA);

        ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(saved.capture());
        assertEquals(0, new BigDecimal("400.00").compareTo(saved.getValue().getTotalPrice()),
                "AUDIT BUG CRIT-01: BookingService overwrote server-calculated $400.00 with client-tampered $0.01.");
    }

    @Test
    void auditBugExposure_CRIT02_userCannotReadAnotherUsersBookingViaIdor() throws Exception {
        Booking aliceBooking = new Booking();
        aliceBooking.setId(777L);
        aliceBooking.setUserId(travelerA.getId());
        aliceBooking.setHotelId(1L);
        aliceBooking.setRoomId(10L);
        aliceBooking.setBookingReference("BKG-777000");
        aliceBooking.setTotalPrice(new BigDecimal("250.00"));
        lenient().when(bookingRepository.findById(777L)).thenReturn(Optional.of(aliceBooking));
        lenient().when(hotelRepository.findById(1L)).thenReturn(Optional.of(sampleHotel(1L, 50L)));
        lenient().when(roomRepository.findById(10L)).thenReturn(Optional.of(sampleRoom(10L, 1L, new BigDecimal("250.00"), 3, 2)));

        authenticateAs(travelerB);
        bookingMockMvc.perform(get("/api/bookings/777"))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditBugExposure_HIGH02_mustRejectPastCheckInDates() {
        LocalDate pastCheckIn = LocalDate.now().minusDays(10);
        LocalDate pastCheckOut = pastCheckIn.plusDays(2);

        lenient().when(hotelRepository.findById(1L)).thenReturn(Optional.of(sampleHotel(1L, 50L)));
        lenient().when(roomRepository.findById(10L)).thenReturn(Optional.of(sampleRoom(10L, 1L, new BigDecimal("100.00"), 3, 2)));
        lenient().when(availabilityRepository.findByRoomIdAndAvailableDate(any(), any()))
                .thenReturn(Optional.of(slot(10L, pastCheckIn, 3, null)));
        lenient().when(availabilityRepository.findAndLockForStay(10L, pastCheckIn, pastCheckOut))
                .thenReturn(List.of(slot(10L, pastCheckIn, 3, null), slot(10L, pastCheckIn.plusDays(1), 3, null)));
        lenient().when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(902L);
            return b;
        });

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                bookingService.createBooking(Map.of(
                        "hotel_id", 1L, "room_id", 10L,
                        "check_in", pastCheckIn.toString(),
                        "check_out", pastCheckOut.toString()
                ), travelerA),
                "AUDIT BUG HIGH-02: BookingService accepts past check-in dates.");
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    void auditBugExposure_HIGH02_mustRejectNegativeRoomCountInventoryInflation() {
        LocalDate checkIn = LocalDate.now().plusDays(12);
        LocalDate checkOut = checkIn.plusDays(1);
        RoomAvailability daySlot = slot(10L, checkIn, 2, null);

        lenient().when(hotelRepository.findById(1L)).thenReturn(Optional.of(sampleHotel(1L, 50L)));
        lenient().when(roomRepository.findById(10L)).thenReturn(Optional.of(sampleRoom(10L, 1L, new BigDecimal("100.00"), 2, 2)));
        lenient().when(availabilityRepository.findByRoomIdAndAvailableDate(10L, checkIn)).thenReturn(Optional.of(daySlot));
        lenient().when(availabilityRepository.findAndLockForStay(10L, checkIn, checkOut)).thenReturn(List.of(daySlot));
        lenient().when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(903L);
            return b;
        });

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                bookingService.createBooking(Map.of(
                        "hotel_id", 1L, "room_id", 10L,
                        "check_in", checkIn.toString(),
                        "check_out", checkOut.toString(),
                        "room_count", -3
                ), travelerA),
                "AUDIT BUG HIGH-02: Negative room_count is accepted and inflates room availability.");
        assertEquals(400, ex.getStatusCode().value());
    }
}
