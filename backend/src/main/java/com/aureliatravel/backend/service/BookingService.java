package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Implements atomic hotel room reservations using PostgreSQL PESSIMISTIC_WRITE row locks.
 */
@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final HotelRepository hotelRepository;
    private final RoomRepository roomRepository;
    private final RoomAvailabilityRepository availabilityRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final NotificationRepository notificationRepository;
    private final SecureRandom random = new SecureRandom();

    public BookingService(
            BookingRepository bookingRepository,
            HotelRepository hotelRepository,
            RoomRepository roomRepository,
            RoomAvailabilityRepository availabilityRepository,
            PaymentTransactionRepository paymentTransactionRepository,
            NotificationRepository notificationRepository
    ) {
        this.bookingRepository = bookingRepository;
        this.hotelRepository = hotelRepository;
        this.roomRepository = roomRepository;
        this.availabilityRepository = availabilityRepository;
        this.paymentTransactionRepository = paymentTransactionRepository;
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public Map<String, Object> createBooking(Map<String, Object> req, AuthUserPrincipal principal) {
        Long hotelId = extractRequiredLong(req, "hotel_id", "hotel_id", "hotelId");
        Long roomId = extractRequiredLong(req, "room_id", "room_id", "roomId", "roomTypeId", "room_type_id");
        LocalDate checkIn = extractRequiredDate(req, "check_in", "check_in", "checkIn");
        LocalDate checkOut = extractRequiredDate(req, "check_out", "check_out", "checkOut");
        int guests = extractGuests(req);
        int roomCount = extractRoomCount(req);

        if (checkIn.isBefore(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "check_in cannot be in the past");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "check_out must be after check_in");
        }
        if (roomCount <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "room_count must be at least 1");
        }
        if (guests <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "guests must be at least 1");
        }
        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        if (nights > 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stay duration cannot exceed 60 nights");
        }

        Hotel hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        if (!Objects.equals(room.getHotelId(), hotel.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Room does not belong to specified hotel");
        }

        // Ensure availability rows exist for every date before acquiring PESSIMISTIC_WRITE locks
        for (LocalDate d = checkIn; d.isBefore(checkOut); d = d.plusDays(1)) {
            LocalDate current = d;
            if (availabilityRepository.findByRoomIdAndAvailableDate(roomId, current).isEmpty()) {
                RoomAvailability ra = new RoomAvailability();
                ra.setRoomId(roomId);
                ra.setAvailableDate(current);
                ra.setAvailableQuantity(room.getTotalQuantity());
                availabilityRepository.saveAndFlush(ra);
            }
        }

        List<RoomAvailability> lockedSlots = availabilityRepository.findAndLockForStay(roomId, checkIn, checkOut);
        if (lockedSlots.size() < nights) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Incomplete room availability calendar for requested dates");
        }

        BigDecimal computedTotal = BigDecimal.ZERO;
        for (RoomAvailability slot : lockedSlots) {
            if (slot.getAvailableQuantity() < roomCount) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Insufficient rooms available on " + slot.getAvailableDate()
                );
            }
            slot.setAvailableQuantity(slot.getAvailableQuantity() - roomCount);
            BigDecimal nightly = slot.getPriceOverride() != null ? slot.getPriceOverride() : room.getPricePerNight();
            computedTotal = computedTotal.add(nightly.multiply(BigDecimal.valueOf(roomCount)));
        }
        availabilityRepository.saveAll(lockedSlots);

        // Always enforce server-calculated pricing; ignore any client-supplied total_price/totalPrice
        BigDecimal totalPrice = computedTotal;
        BigDecimal rate = hotel.getCommissionRate() != null ? hotel.getCommissionRate() : new BigDecimal("10.00");
        BigDecimal commission = totalPrice.multiply(rate)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

        Booking booking = new Booking();
        booking.setBookingReference("BKG-" + String.format("%06d", random.nextInt(1_000_000)));
        booking.setUserId(principal != null ? principal.getId() : null);
        booking.setHotelId(hotel.getId());
        booking.setRoomId(room.getId());
        booking.setCheckIn(checkIn);
        booking.setCheckOut(checkOut);
        booking.setGuests(guests);
        booking.setRoomCount(roomCount);
        booking.setTotalPrice(totalPrice);
        booking.setCommission(commission);
        booking.setStatus("pending");
        booking.setPaymentMethod(String.valueOf(req.getOrDefault("payment_method", "card")));
        booking.setGuestFirstName(strOrNull(req.get("guest_first_name"), req.get("firstName")));
        booking.setGuestLastName(strOrNull(req.get("guest_last_name"), req.get("lastName")));
        booking.setGuestEmail(strOrNull(req.get("guest_email"), req.get("email")));
        booking.setGuestCountry(strOrNull(req.get("guest_country"), req.get("country")));
        booking.setGuestPhone(strOrNull(req.get("guest_phone"), req.get("phone")));
        booking.setArrivalTime(strOrNull(req.get("arrival_time"), req.get("arrivalTime")));
        booking.setSpecialRequests(strOrNull(req.get("special_requests"), req.get("specialRequests")));

        booking = bookingRepository.save(booking);

        PaymentTransaction tx = new PaymentTransaction();
        tx.setBookingId(booking.getId());
        tx.setUserId(booking.getUserId());
        tx.setAmount(totalPrice);
        tx.setPaymentMethod(booking.getPaymentMethod());
        tx.setStatus("pending");
        paymentTransactionRepository.save(tx);

        if (hotel.getManagerId() != null) {
            Notification n = new Notification();
            n.setUserId(hotel.getManagerId());
            n.setTitle("New Booking Received");
            n.setMessage("Booking " + booking.getBookingReference() + " created for " + hotel.getName());
            n.setType("booking");
            n.setLink("/admin/bookings");
            notificationRepository.save(n);
        }

        return Map.of(
                "success", true,
                "message", "Booking created successfully",
                "bookingId", booking.getId(),
                "bookingReference", booking.getBookingReference(),
                "data", toBookingMap(booking, hotel, room)
        );
    }

    @Transactional
    public Map<String, Object> confirmBooking(Long bookingId, Map<String, Object> req) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        booking.setStatus("confirmed");
        if (req != null && req.get("payment_method") != null) {
            booking.setPaymentMethod(String.valueOf(req.get("payment_method")));
        }
        bookingRepository.save(booking);

        List<PaymentTransaction> txs = paymentTransactionRepository.findByBookingId(bookingId);
        for (PaymentTransaction tx : txs) {
            tx.setStatus("succeeded");
            tx.setProviderReference("PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        }
        paymentTransactionRepository.saveAll(txs);

        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);
        Room room = roomRepository.findById(booking.getRoomId()).orElse(null);
        return Map.of(
                "success", true,
                "message", "Booking confirmed",
                "data", toBookingMap(booking, hotel, room)
        );
    }

    public List<Map<String, Object>> myBookings(AuthUserPrincipal principal) {
        return bookingRepository.findByUserIdOrderByCreatedAtDesc(principal.getId()).stream()
                .map(b -> toBookingMap(
                        b,
                        hotelRepository.findById(b.getHotelId()).orElse(null),
                        roomRepository.findById(b.getRoomId()).orElse(null)
                ))
                .toList();
    }

    public List<Map<String, Object>> managerBookings(AuthUserPrincipal principal) {
        List<Long> hotelIds = hotelRepository.findByManagerIdOrderByCreatedAtDesc(principal.getId()).stream()
                .map(Hotel::getId)
                .toList();
        if (hotelIds.isEmpty()) {
            return List.of();
        }
        return bookingRepository.findByHotelIdInOrderByCreatedAtDesc(hotelIds).stream()
                .map(b -> toBookingMap(
                        b,
                        hotelRepository.findById(b.getHotelId()).orElse(null),
                        roomRepository.findById(b.getRoomId()).orElse(null)
                ))
                .toList();
    }

    public List<Map<String, Object>> hotelBookings(Long hotelId) {
        return hotelBookings(hotelId, null);
    }

    public List<Map<String, Object>> hotelBookings(Long hotelId, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (principal == null || (!principal.isAdmin() && !Objects.equals(hotel.getManagerId(), principal.getId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to view bookings for this hotel");
        }
        Room fallbackRoom = null;
        return bookingRepository.findByHotelIdOrderByCreatedAtDesc(hotelId).stream()
                .map(b -> toBookingMap(
                        b,
                        hotel,
                        roomRepository.findById(b.getRoomId()).orElse(fallbackRoom)
                ))
                .toList();
    }

    @Transactional
    public Map<String, Object> updateStatus(Long bookingId, String status) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        return applyStatusUpdate(booking, status);
    }

    @Transactional
    public Map<String, Object> updateStatus(Long bookingId, String status, AuthUserPrincipal principal) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);
        boolean isHotelOwner = hotel != null && principal != null && Objects.equals(hotel.getManagerId(), principal.getId());
        if (principal == null || (!principal.isAdmin() && !isHotelOwner)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to update booking status");
        }
        return applyStatusUpdate(booking, status);
    }

    private Map<String, Object> applyStatusUpdate(Booking booking, String status) {
        if ("cancelled".equalsIgnoreCase(status) && !"cancelled".equalsIgnoreCase(booking.getStatus())) {
            List<RoomAvailability> slots = availabilityRepository.findAndLockForStay(
                    booking.getRoomId(), booking.getCheckIn(), booking.getCheckOut()
            );
            for (RoomAvailability slot : slots) {
                slot.setAvailableQuantity(slot.getAvailableQuantity() + booking.getRoomCount());
            }
            availabilityRepository.saveAll(slots);
        }
        booking.setStatus(status);
        bookingRepository.save(booking);
        return Map.of("success", true, "data", toBookingMap(booking, null, null));
    }

    public Map<String, Object> getById(Long id, AuthUserPrincipal principal) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);
        boolean isOwner = principal != null && booking.getUserId() != null && Objects.equals(booking.getUserId(), principal.getId());
        boolean isHotelManager = principal != null && hotel != null && hotel.getManagerId() != null && Objects.equals(hotel.getManagerId(), principal.getId());
        boolean isAdmin = principal != null && principal.isAdmin();

        if (!isOwner && !isHotelManager && !isAdmin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to access this booking");
        }

        return toBookingMap(
                booking,
                hotel,
                roomRepository.findById(booking.getRoomId()).orElse(null)
        );
    }

    @Transactional
    public void cancelAndDelete(Long id, AuthUserPrincipal principal) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);
        boolean isOwner = principal != null && booking.getUserId() != null && Objects.equals(booking.getUserId(), principal.getId());
        boolean isHotelManager = principal != null && hotel != null && hotel.getManagerId() != null && Objects.equals(hotel.getManagerId(), principal.getId());
        boolean isAdmin = principal != null && principal.isAdmin();

        if (!isOwner && !isHotelManager && !isAdmin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to delete this booking");
        }
        applyStatusUpdate(booking, "cancelled");
        bookingRepository.deleteById(id);
    }

    private Map<String, Object> toBookingMap(Booking b, Hotel hotel, Room room) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", b.getId());
        map.put("booking_reference", b.getBookingReference());
        map.put("user_id", b.getUserId());
        map.put("hotel_id", b.getHotelId());
        map.put("room_id", b.getRoomId());
        map.put("check_in", b.getCheckIn());
        map.put("check_out", b.getCheckOut());
        map.put("guests", b.getGuests());
        map.put("room_count", b.getRoomCount());
        map.put("total_price", b.getTotalPrice());
        map.put("commission", b.getCommission());
        map.put("commission_status", b.getCommissionStatus());
        map.put("status", b.getStatus());
        map.put("payment_method", b.getPaymentMethod());
        map.put("guest_first_name", b.getGuestFirstName());
        map.put("guest_last_name", b.getGuestLastName());
        map.put("guest_email", b.getGuestEmail());
        map.put("guest_phone", b.getGuestPhone());
        map.put("created_at", b.getCreatedAt());
        if (hotel != null) {
            map.put("hotel_name", hotel.getName());
            map.put("hotel_city", hotel.getCity());
        }
        if (room != null) {
            map.put("room_name", room.getName());
            map.put("price_per_night", room.getPricePerNight());
        }
        return map;
    }

    private Long extractRequiredLong(Map<String, Object> req, String canonicalField, String... candidateKeys) {
        for (String key : candidateKeys) {
            Object val = req.get(key);
            if (val != null) {
                String raw = String.valueOf(val).trim();
                if (!raw.isBlank() && !"null".equalsIgnoreCase(raw)) {
                    try {
                        return Long.parseLong(raw);
                    } catch (NumberFormatException ex) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid numeric value for field: " + canonicalField);
                    }
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing required field: " + canonicalField);
    }

    private LocalDate extractRequiredDate(Map<String, Object> req, String canonicalField, String... candidateKeys) {
        for (String key : candidateKeys) {
            Object val = req.get(key);
            if (val != null) {
                String raw = String.valueOf(val).trim();
                if (!raw.isBlank() && !"null".equalsIgnoreCase(raw)) {
                    try {
                        return LocalDate.parse(raw);
                    } catch (Exception ex) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid ISO date for field: " + canonicalField);
                    }
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing required field: " + canonicalField);
    }

    private int extractGuests(Map<String, Object> req) {
        if (req.get("guests") != null) {
            return toInt(req.get("guests"), 1);
        }
        if (req.get("adults") != null || req.get("children") != null) {
            int adults = toInt(req.get("adults"), 1);
            int children = Math.max(0, toInt(req.get("children"), 0));
            return adults + children;
        }
        return 1;
    }

    private int extractRoomCount(Map<String, Object> req) {
        Object val = req.get("room_count");
        if (val == null) val = req.get("roomCount");
        if (val == null) val = req.get("quantity");
        return toInt(val, 1);
    }

    private int toInt(Object val, int fallback) {
        if (val == null) return fallback;
        String raw = String.valueOf(val).trim();
        if (raw.isBlank() || "null".equalsIgnoreCase(raw)) return fallback;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid integer value: " + raw);
        }
    }

    private String strOrNull(Object a, Object b) {
        Object val = a != null ? a : b;
        return val == null ? null : String.valueOf(val);
    }
}
