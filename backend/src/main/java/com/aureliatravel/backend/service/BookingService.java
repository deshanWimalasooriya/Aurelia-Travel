package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Booking lifecycle with inventory held in room_availability.
 *
 * <pre>
 *   pending ──confirm──▶ confirmed ──▶ completed
 *      │                    │
 *      ├──cancel────────────┴──▶ cancelled
 *      └──(not confirmed within {@link #PENDING_HOLD})──▶ expired
 * </pre>
 *
 * <p>Security rules (NS-01, NS-13, NS-14):
 * <ul>
 *   <li>Only the booking's owner, the hotel's manager, an admin, or a guest holding the booking's
 *       secret token may confirm it, and only while it is pending.</li>
 *   <li>Confirming never marks a payment as succeeded: there is no payment provider yet, so the
 *       transaction stays pending until the hotel records the payment.</li>
 *   <li>Status changes follow {@link #TRANSITIONS}; cancelled bookings are kept, not deleted.</li>
 *   <li>Guests can cancel until the deadline stored with their booking; the hotel can at any time.</li>
 *   <li>Unconfirmed holds expire and give their rooms back.</li>
 * </ul>
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    public static final Duration PENDING_HOLD = Duration.ofMinutes(30);
    static final int MAX_ROOMS_PER_BOOKING = 10;
    /** Every hotel is in Sri Lanka, so check-in times are Sri Lankan whatever the server's zone. */
    static final ZoneId HOTEL_ZONE = ZoneId.of("Asia/Colombo");
    private static final DateTimeFormatter DEADLINE_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH).withZone(HOTEL_ZONE);
    static final Set<String> PAYMENT_METHODS = Set.of("card", "arrival");
    static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "pending", Set.of("confirmed", "cancelled", "expired"),
            "confirmed", Set.of("completed", "cancelled"),
            "completed", Set.of(),
            "cancelled", Set.of(),
            "expired", Set.of()
    );
    /** Bookings that make someone a guest; unconfirmed, cancelled and expired ones don't. */
    private static final Set<String> GUEST_BOOKINGS = Set.of("confirmed", "completed");
    /** Statuses whose rooms are still subtracted from room_availability. */
    private static final Set<String> HOLDS_INVENTORY = Set.of("pending", "confirmed");
    private static final char[] REFERENCE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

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

    // ------------------------------------------------------------------ create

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
        if (roomCount <= 0 || roomCount > MAX_ROOMS_PER_BOOKING) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "room_count must be between 1 and " + MAX_ROOMS_PER_BOOKING);
        }
        if (guests <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "guests must be at least 1");
        }
        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        if (nights > 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stay duration cannot exceed 60 nights");
        }
        String paymentMethod = normalizePaymentMethod(req.get("payment_method"), "card");

        Hotel hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (!HotelService.isPubliclyVisible(hotel)) {
            // Pending, rejected or deactivated hotels are not bookable.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found");
        }
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        if (!Objects.equals(room.getHotelId(), hotel.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Room does not belong to specified hotel");
        }
        if (Boolean.FALSE.equals(room.getIsActive())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found");
        }
        if (room.getMaxGuests() != null && guests > room.getMaxGuests() * roomCount) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Too many guests: this room sleeps " + room.getMaxGuests() + " per room");
        }

        String guestToken = null;
        if (principal == null) {
            if (str(req.get("guest_email"), req.get("email")) == null || str(req.get("guest_first_name"), req.get("firstName")) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Guest bookings need a name and an email address");
            }
            guestToken = newGuestToken();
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
        booking.setBookingReference(newBookingReference());
        booking.setUserId(principal != null ? principal.getId() : null);
        booking.setHotelId(hotel.getId());
        booking.setRoomId(room.getId());
        booking.setCheckIn(checkIn);
        booking.setCheckOut(checkOut);
        booking.setCancelUntil(cancelDeadline(checkIn, hotel));
        booking.setGuests(guests);
        booking.setRoomCount(roomCount);
        booking.setTotalPrice(totalPrice);
        booking.setCommission(commission);
        booking.setStatus("pending");
        booking.setPaymentMethod(paymentMethod);
        booking.setGuestFirstName(limit(str(req.get("guest_first_name"), req.get("firstName")), 120));
        booking.setGuestLastName(limit(str(req.get("guest_last_name"), req.get("lastName")), 120));
        booking.setGuestEmail(limit(str(req.get("guest_email"), req.get("email")), 255));
        booking.setGuestCountry(limit(str(req.get("guest_country"), req.get("country")), 100));
        booking.setGuestPhone(limit(str(req.get("guest_phone"), req.get("phone")), 50));
        booking.setArrivalTime(limit(str(req.get("arrival_time"), req.get("arrivalTime")), 50));
        booking.setSpecialRequests(limit(str(req.get("special_requests"), req.get("specialRequests")), 2000));
        booking.setGuestTokenHash(guestToken != null ? sha256Hex(guestToken) : null);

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

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("message", "Booking created successfully");
        out.put("bookingId", booking.getId());
        out.put("bookingReference", booking.getBookingReference());
        out.put("holdExpiresAt", booking.getCreatedAt() != null ? booking.getCreatedAt().plus(PENDING_HOLD) : null);
        if (guestToken != null) {
            // Shown once; only its hash is stored. The guest needs it to confirm this booking.
            out.put("guestToken", guestToken);
        }
        out.put("data", toBookingMap(booking, hotel, room));
        return out;
    }

    // ------------------------------------------------------------------ confirm

    /**
     * Finalises a pending booking. Allowed for the booking's owner, the hotel's manager, an admin,
     * or (for guest bookings) whoever holds the guest token returned at creation (NS-01).
     * Payment is not marked as received: there is no payment provider to prove it.
     */
    @Transactional
    public Map<String, Object> confirmBooking(Long bookingId, Map<String, Object> req, AuthUserPrincipal principal) {
        Booking booking = bookingRepository.findAndLockById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);

        boolean isOwner = principal != null && booking.getUserId() != null && Objects.equals(booking.getUserId(), principal.getId());
        boolean isManager = hotel != null && HotelService.canManage(hotel, principal);
        boolean hasGuestToken = booking.getUserId() == null && guestTokenMatches(booking, req);
        if (!isOwner && !isManager && !hasGuestToken) {
            // Same answer as a missing booking, so ids can't be probed.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found");
        }

        if ("pending".equals(booking.getStatus()) && isHoldExpired(booking)) {
            // BookingExpiryJob releases the rooms; this request just refuses the late confirmation.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This reservation hold has expired. Please book again.");
        }
        if (!"pending".equals(booking.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only pending bookings can be confirmed");
        }

        if (req != null && req.get("payment_method") != null) {
            booking.setPaymentMethod(normalizePaymentMethod(req.get("payment_method"), booking.getPaymentMethod()));
            for (PaymentTransaction tx : paymentTransactionRepository.findByBookingId(bookingId)) {
                tx.setPaymentMethod(booking.getPaymentMethod());
                paymentTransactionRepository.save(tx);
            }
        }
        transition(booking, "confirmed");

        Room room = roomRepository.findById(booking.getRoomId()).orElse(null);
        Map<String, Object> data = toBookingMap(booking, hotel, room);
        data.put("payment_status", "pending");
        return Map.of(
                "success", true,
                "message", "Booking confirmed",
                "data", data
        );
    }

    // ------------------------------------------------------------------ queries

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

    /**
     * Guests of the caller's own hotels, biggest total first. Built only from the details given in
     * those bookings: a manager doesn't get the traveller's account data or stays at other hotels.
     */
    public List<Map<String, Object>> managerGuests(AuthUserPrincipal principal) {
        List<Long> hotelIds = hotelRepository.findByManagerIdOrderByCreatedAtDesc(principal.getId()).stream()
                .map(Hotel::getId)
                .toList();
        if (hotelIds.isEmpty()) {
            return List.of();
        }
        // Newest booking first, so the first one of each guest has their latest contact details.
        Map<String, List<Booking>> byGuest = new LinkedHashMap<>();
        for (Booking b : bookingRepository.findByHotelIdInOrderByCreatedAtDesc(hotelIds)) {
            if (b.getStatus() != null && GUEST_BOOKINGS.contains(b.getStatus().toLowerCase(Locale.ROOT))) {
                byGuest.computeIfAbsent(guestKey(b), k -> new ArrayList<>()).add(b);
            }
        }
        return byGuest.values().stream()
                .map(BookingService::toGuestMap)
                .sorted(Comparator.comparing((Map<String, Object> g) -> (BigDecimal) g.get("total_spent")).reversed())
                .toList();
    }

    private static String guestKey(Booking b) {
        if (b.getUserId() != null) {
            return "user:" + b.getUserId();
        }
        return b.getGuestEmail() != null && !b.getGuestEmail().isBlank()
                ? "email:" + b.getGuestEmail().trim().toLowerCase(Locale.ROOT)
                : "booking:" + b.getId();
    }

    private static Map<String, Object> toGuestMap(List<Booking> bookings) {
        Booking latest = bookings.get(0);
        LocalDate today = LocalDate.now();
        String name = ((latest.getGuestFirstName() == null ? "" : latest.getGuestFirstName()) + " "
                + (latest.getGuestLastName() == null ? "" : latest.getGuestLastName())).trim();
        Map<String, Object> guest = new LinkedHashMap<>();
        guest.put("id", latest.getId());
        guest.put("name", name.isEmpty() ? "Guest" : name);
        guest.put("email", latest.getGuestEmail());
        guest.put("phone", latest.getGuestPhone());
        guest.put("country", latest.getGuestCountry());
        guest.put("total_bookings", bookings.size());
        guest.put("total_spent", bookings.stream().map(Booking::getTotalPrice).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        guest.put("last_visit", bookings.stream().map(Booking::getCheckIn)
                .filter(d -> !d.isAfter(today)).max(Comparator.naturalOrder()).orElse(null));
        guest.put("next_visit", bookings.stream().map(Booking::getCheckIn)
                .filter(d -> d.isAfter(today)).min(Comparator.naturalOrder()).orElse(null));
        return guest;
    }

    public List<Map<String, Object>> hotelBookings(Long hotelId, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (!HotelService.canManage(hotel, principal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to view bookings for this hotel");
        }
        return bookingRepository.findByHotelIdOrderByCreatedAtDesc(hotelId).stream()
                .map(b -> toBookingMap(
                        b,
                        hotel,
                        roomRepository.findById(b.getRoomId()).orElse(null)
                ))
                .toList();
    }

    public Map<String, Object> getById(Long id, AuthUserPrincipal principal) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);
        boolean isOwner = principal != null && booking.getUserId() != null && Objects.equals(booking.getUserId(), principal.getId());
        boolean isHotelManager = hotel != null && HotelService.canManage(hotel, principal);

        if (!isOwner && !isHotelManager) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to access this booking");
        }

        return toBookingMap(
                booking,
                hotel,
                roomRepository.findById(booking.getRoomId()).orElse(null)
        );
    }

    // ------------------------------------------------------------------ status changes

    /** Hotel manager or admin moves a booking along {@link #TRANSITIONS} (NS-14). */
    @Transactional
    public Map<String, Object> updateStatus(Long bookingId, String status, AuthUserPrincipal principal) {
        Booking booking = bookingRepository.findAndLockById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);
        if (hotel == null || !HotelService.canManage(hotel, principal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to update booking status");
        }
        String target = status == null ? "" : status.trim().toLowerCase(Locale.ROOT);
        if (!TRANSITIONS.containsKey(target) || "expired".equals(target)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown booking status: " + status);
        }
        if ("cancelled".equals(target)) {
            cancel(booking, hotel, principal);
        } else {
            transition(booking, target);
        }
        return Map.of("success", true, "data", toBookingMap(booking, hotel, null));
    }

    /**
     * Cancels a booking and gives its rooms back. The row is kept for the guest's history and the
     * hotel's records (NS-14). Guests can cancel until {@link #cancelDeadline}, or at any time
     * while the booking is still an unconfirmed hold; the hotel's manager and admins at any time.
     */
    @Transactional
    public Map<String, Object> cancelBooking(Long id, AuthUserPrincipal principal) {
        Booking booking = bookingRepository.findAndLockById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
        Hotel hotel = hotelRepository.findById(booking.getHotelId()).orElse(null);
        boolean isOwner = principal != null && booking.getUserId() != null && Objects.equals(booking.getUserId(), principal.getId());
        boolean isHotelManager = hotel != null && HotelService.canManage(hotel, principal);

        if (!isOwner && !isHotelManager) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to cancel this booking");
        }
        if (!isHotelManager && "confirmed".equalsIgnoreCase(booking.getStatus())) {
            Instant deadline = cancelDeadline(booking, hotel);
            if (!Instant.now().isBefore(deadline)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This booking could be cancelled until "
                        + DEADLINE_FORMAT.format(deadline) + " (Sri Lanka time). Please contact the hotel.");
            }
        }
        cancel(booking, hotel, principal);
        return Map.of("success", true, "message", "Booking cancelled");
    }

    private void cancel(Booking booking, Hotel hotel, AuthUserPrincipal actor) {
        if ("cancelled".equalsIgnoreCase(booking.getStatus())) {
            return; // A repeated click: nothing to undo, nobody to tell again.
        }
        transition(booking, "cancelled");

        boolean refundDue = false;
        for (PaymentTransaction tx : paymentTransactionRepository.findByBookingId(booking.getId())) {
            if ("pending".equalsIgnoreCase(tx.getStatus())) {
                tx.setStatus("cancelled"); // Nothing was collected, so nothing is owed any more.
                paymentTransactionRepository.save(tx);
            } else if ("succeeded".equalsIgnoreCase(tx.getStatus())) {
                refundDue = true; // Kept as it is: the money was received and has to be returned.
            }
        }

        String hotelName = hotel != null ? hotel.getName() : "the hotel";
        String what = "Booking " + booking.getBookingReference() + " at " + hotelName + " was cancelled.";
        if (hotel != null) {
            notifyUnlessActor(hotel.getManagerId(), actor,
                    what + (refundDue ? " It was already paid, so a refund is due." : ""), "/admin/bookings");
        }
        notifyUnlessActor(booking.getUserId(), actor, what, "/my-bookings");
    }

    private void notifyUnlessActor(Long userId, AuthUserPrincipal actor, String message, String link) {
        if (userId == null || (actor != null && Objects.equals(userId, actor.getId()))) {
            return;
        }
        Notification n = new Notification();
        n.setUserId(userId);
        n.setTitle("Booking Cancelled");
        n.setMessage(message);
        n.setType("booking");
        n.setLink(link);
        notificationRepository.save(n);
    }

    private static Instant cancelDeadline(Booking booking, Hotel hotel) {
        return booking.getCancelUntil() != null ? booking.getCancelUntil() : cancelDeadline(booking.getCheckIn(), hotel);
    }

    /** The hotel's check-in time on the first day, minus its cancellation window. */
    static Instant cancelDeadline(LocalDate checkIn, Hotel hotel) {
        LocalTime time = LocalTime.of(14, 0);
        int hours = 24;
        if (hotel != null) {
            if (hotel.getCancellationPolicyHours() != null) {
                hours = hotel.getCancellationPolicyHours();
            }
            try {
                if (hotel.getCheckInTime() != null) time = LocalTime.parse(hotel.getCheckInTime());
            } catch (DateTimeParseException ex) {
                log.warn("Hotel {} has an unreadable check-in time; using {}", hotel.getId(), time);
            }
        }
        return checkIn.atTime(time).atZone(HOTEL_ZONE).toInstant().minus(Duration.ofHours(hours));
    }

    private static boolean guestCanCancel(Booking booking, Instant deadline) {
        return "pending".equalsIgnoreCase(booking.getStatus())
                || ("confirmed".equalsIgnoreCase(booking.getStatus()) && Instant.now().isBefore(deadline));
    }

    /**
     * Expires unconfirmed holds older than {@link #PENDING_HOLD} and returns their rooms (NS-13).
     * Called by {@link BookingExpiryJob}.
     */
    @Transactional
    public int expireStaleBookings(Instant now) {
        List<Booking> stale = bookingRepository.findByStatusAndCreatedAtBefore("pending", now.minus(PENDING_HOLD));
        for (Booking booking : stale) {
            transition(booking, "expired");
        }
        if (!stale.isEmpty()) {
            log.info("Expired {} unconfirmed booking hold(s)", stale.size());
        }
        return stale.size();
    }

    /** Applies a status change if allowed and keeps room_availability in step. */
    private void transition(Booking booking, String target) {
        String current = booking.getStatus() == null ? "pending" : booking.getStatus().toLowerCase(Locale.ROOT);
        if (current.equals(target)) {
            return;
        }
        if (!TRANSITIONS.getOrDefault(current, Set.of()).contains(target)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot change a " + current + " booking to " + target);
        }
        if (HOLDS_INVENTORY.contains(current) && !HOLDS_INVENTORY.contains(target)) {
            releaseInventory(booking);
        }
        booking.setStatus(target);
        bookingRepository.save(booking);
    }

    private void releaseInventory(Booking booking) {
        List<RoomAvailability> slots = availabilityRepository.findAndLockForStay(
                booking.getRoomId(), booking.getCheckIn(), booking.getCheckOut()
        );
        for (RoomAvailability slot : slots) {
            slot.setAvailableQuantity(slot.getAvailableQuantity() + booking.getRoomCount());
        }
        availabilityRepository.saveAll(slots);
    }

    private boolean isHoldExpired(Booking booking) {
        return booking.getCreatedAt() != null && booking.getCreatedAt().plus(PENDING_HOLD).isBefore(Instant.now());
    }

    // ------------------------------------------------------------------ guest tokens

    private String newGuestToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static boolean guestTokenMatches(Booking booking, Map<String, Object> req) {
        if (booking.getGuestTokenHash() == null || req == null) return false;
        Object raw = req.get("guest_token") != null ? req.get("guest_token") : req.get("guestToken");
        if (raw == null || String.valueOf(raw).isBlank()) return false;
        return MessageDigest.isEqual(
                sha256Hex(String.valueOf(raw)).getBytes(StandardCharsets.US_ASCII),
                booking.getGuestTokenHash().getBytes(StandardCharsets.US_ASCII)
        );
    }

    static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private String newBookingReference() {
        StringBuilder sb = new StringBuilder("BKG-");
        for (int i = 0; i < 10; i++) {
            sb.append(REFERENCE_ALPHABET[random.nextInt(REFERENCE_ALPHABET.length)]);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ mapping & parsing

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
        if (b.getCheckIn() != null) {
            Instant deadline = cancelDeadline(b, hotel);
            map.put("cancel_until", deadline);
            map.put("can_cancel", guestCanCancel(b, deadline));
        }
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

    private static String normalizePaymentMethod(Object raw, String fallback) {
        if (raw == null || String.valueOf(raw).isBlank()) return fallback;
        String method = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        if (!PAYMENT_METHODS.contains(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "payment_method must be one of " + PAYMENT_METHODS);
        }
        return method;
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

    /** First non-blank value of a or b, as a trimmed string, else null. */
    private static String str(Object a, Object b) {
        for (Object v : new Object[]{a, b}) {
            if (v != null && !String.valueOf(v).isBlank()) return String.valueOf(v).trim();
        }
        return null;
    }

    private static String limit(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
