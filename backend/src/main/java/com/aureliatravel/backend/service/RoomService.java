package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.Room;
import com.aureliatravel.backend.entity.RoomAvailability;
import com.aureliatravel.backend.entity.RoomImage;
import com.aureliatravel.backend.repository.BookingRepository;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.RoomAvailabilityRepository;
import com.aureliatravel.backend.repository.RoomImageRepository;
import com.aureliatravel.backend.repository.RoomRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Room management for hotel managers and admins. Every operation checks that the caller manages
 * the room's hotel (NS-04); values are range-checked and descriptions sanitised (NS-05).
 */
@Service
public class RoomService {

    static final BigDecimal MAX_ROOM_PRICE = new BigDecimal("1000000");
    static final int CALENDAR_DAYS = 60;
    private static final int MAX_FEATURES = 40;
    private static final int MAX_FEATURE_LENGTH = 100;
    /** Bookings that still need the room. */
    private static final List<String> OPEN_BOOKINGS = List.of("pending", "confirmed");

    private final HotelRepository hotelRepository;
    private final RoomRepository roomRepository;
    private final RoomImageRepository roomImageRepository;
    private final RoomAvailabilityRepository availabilityRepository;
    private final BookingRepository bookingRepository;
    private final HotelService hotelService;
    private final ImageUrlPolicy imageUrlPolicy;

    public RoomService(
            HotelRepository hotelRepository,
            RoomRepository roomRepository,
            RoomImageRepository roomImageRepository,
            RoomAvailabilityRepository availabilityRepository,
            BookingRepository bookingRepository,
            HotelService hotelService,
            ImageUrlPolicy imageUrlPolicy
    ) {
        this.hotelRepository = hotelRepository;
        this.roomRepository = roomRepository;
        this.roomImageRepository = roomImageRepository;
        this.availabilityRepository = availabilityRepository;
        this.bookingRepository = bookingRepository;
        this.hotelService = hotelService;
        this.imageUrlPolicy = imageUrlPolicy;
    }

    /** The caller's rooms, hidden ones included; one hotel only when hotelId is given. */
    public List<Map<String, Object>> listManagedRooms(Long hotelId, AuthUserPrincipal principal) {
        List<Long> hotelIds = hotelId != null
                ? List.of(requireManagedHotel(hotelId, principal).getId())
                : hotelRepository.findByManagerIdOrderByCreatedAtDesc(principal.getId()).stream().map(Hotel::getId).toList();
        if (hotelIds.isEmpty()) {
            return List.of();
        }
        return roomRepository.findByHotelIdInAndDeletedAtIsNullOrderByCreatedAtDesc(hotelIds).stream()
                .map(this::toManagerMap)
                .toList();
    }

    @Transactional
    public Map<String, Object> createRoom(Long hotelId, Map<String, Object> req, AuthUserPrincipal principal) {
        Hotel hotel = requireManagedHotel(hotelId, principal);
        if (first(req, "title", "name") == null) {
            throw badRequest("A room name is required");
        }
        if (first(req, "base_price_per_night", "price_per_night") == null) {
            throw badRequest("A price per night is required");
        }
        Room room = new Room();
        room.setHotelId(hotel.getId());
        applyFields(room, req);
        room = roomRepository.save(room);
        replacePhotos(room.getId(), req);

        LocalDate today = LocalDate.now();
        List<RoomAvailability> calendar = new ArrayList<>();
        for (int i = 0; i < CALENDAR_DAYS; i++) {
            RoomAvailability slot = new RoomAvailability();
            slot.setRoomId(room.getId());
            slot.setAvailableDate(today.plusDays(i));
            slot.setAvailableQuantity(room.getTotalQuantity());
            calendar.add(slot);
        }
        availabilityRepository.saveAll(calendar);
        return toManagerMap(room);
    }

    /** Changes only the fields present in the request. A room can't be moved to another hotel. */
    @Transactional
    public Map<String, Object> updateRoom(Long roomId, Map<String, Object> req, AuthUserPrincipal principal) {
        Room room = requireManagedRoom(roomId, principal);
        int previousStock = room.getTotalQuantity();
        applyFields(room, req);
        adjustCalendar(room, room.getTotalQuantity() - previousStock);
        room.setUpdatedAt(Instant.now());
        room = roomRepository.save(room);
        replacePhotos(room.getId(), req);
        return toManagerMap(room);
    }

    /**
     * Archives a room. The row stays because deleting it would cascade into its bookings. Refused
     * while guests still have a stay ahead; the manager can hide the room in the meantime.
     */
    @Transactional
    public void deleteRoom(Long roomId, AuthUserPrincipal principal) {
        Room room = requireManagedRoom(roomId, principal);
        if (bookingRepository.existsByRoomIdAndStatusInAndCheckOutAfter(roomId, OPEN_BOOKINGS, LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This room has upcoming bookings. Hide it instead, and delete it after the last stay.");
        }
        room.setIsActive(false);
        room.setDeletedAt(Instant.now());
        room.setUpdatedAt(Instant.now());
        roomRepository.save(room);
    }

    private Hotel requireManagedHotel(Long hotelId, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (!HotelService.canManage(hotel, principal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of hotel");
        }
        return hotel;
    }

    private Room requireManagedRoom(Long roomId, AuthUserPrincipal principal) {
        Room room = roomRepository.findById(roomId)
                .filter(r -> r.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        requireManagedHotel(room.getHotelId(), principal);
        return room;
    }

    /** Moves the free-room count of every remaining night by the same amount as the total stock. */
    private void adjustCalendar(Room room, int difference) {
        if (difference == 0) {
            return;
        }
        List<RoomAvailability> nights = availabilityRepository.findAndLockFrom(room.getId(), LocalDate.now());
        for (RoomAvailability night : nights) {
            int free = night.getAvailableQuantity() + difference;
            if (free < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Too many rooms are already booked on "
                        + night.getAvailableDate() + " to lower the stock to " + room.getTotalQuantity());
            }
            night.setAvailableQuantity(free);
        }
        availabilityRepository.saveAll(nights);
    }

    private void replacePhotos(Long roomId, Map<String, Object> req) {
        if (!(req.get("images") instanceof List<?> photos)) {
            return;
        }
        Set<String> alreadyStored = new HashSet<>(roomRepository.findImageUrlsByRoomId(roomId));
        List<String> urls = imageUrlPolicy.readPhotoList(photos, alreadyStored, "Room image");
        roomImageRepository.deleteByRoomId(roomId);
        for (int i = 0; i < urls.size(); i++) {
            RoomImage image = new RoomImage();
            image.setRoomId(roomId);
            image.setImageUrl(urls.get(i));
            image.setIsPrimary(i == 0);
            roomImageRepository.save(image);
        }
        roomImageRepository.flush();
    }

    private void applyFields(Room room, Map<String, Object> req) {
        Object name = first(req, "title", "name");
        if (name != null) {
            String value = String.valueOf(name).trim();
            if (value.isEmpty() || value.length() > 150) {
                throw badRequest("Room name must be 1-150 characters");
            }
            room.setName(value);
        }
        Object price = first(req, "base_price_per_night", "price_per_night");
        if (price != null) {
            room.setPricePerNight(parsePrice(price));
        }
        if (req.get("total_quantity") != null) {
            room.setTotalQuantity(parseInt(req.get("total_quantity"), "total_quantity", 1, 500));
        }
        applyOccupancy(room, req);

        if (req.get("description") != null) room.setDescription(HotelService.sanitizeRichText(req.get("description")));
        if (req.get("room_type") != null) room.setRoomType(text(req, "room_type", 80, "Standard"));
        if (req.containsKey("bed_type")) room.setBedType(text(req, "bed_type", 80, null));
        if (req.containsKey("view_type")) room.setViewType(text(req, "view_type", 80, null));
        if (req.get("bathroom_type") != null) room.setBathroomType(text(req, "bathroom_type", 80, "Private En-suite"));
        if (req.containsKey("size_sqm")) {
            Object size = req.get("size_sqm");
            room.setSizeSqm(size == null || String.valueOf(size).isBlank() ? null : parseInt(size, "size_sqm", 1, 10000));
        }
        if (req.get("has_breakfast") != null) room.setHasBreakfast(parseBoolean(req.get("has_breakfast")));
        if (req.get("is_refundable") != null) room.setIsRefundable(parseBoolean(req.get("is_refundable")));
        if (req.get("smoking_allowed") != null) room.setSmokingAllowed(parseBoolean(req.get("smoking_allowed")));
        if (req.get("is_active") != null) room.setIsActive(parseBoolean(req.get("is_active")));
        if (req.get("custom_features") != null) room.setCustomFeatures(parseFeatures(req.get("custom_features")));
        if (req.get("room_amenities") != null) room.setRoomAmenities(parseFeatures(req.get("room_amenities")));
        if (req.get("bathroom_amenities") != null) room.setBathroomAmenities(parseFeatures(req.get("bathroom_amenities")));
    }

    /** Guests per room is adults plus children; bookings are checked against that total. */
    private static void applyOccupancy(Room room, Map<String, Object> req) {
        if (req.get("max_adults") != null || req.get("max_children") != null) {
            int children = req.get("max_children") != null
                    ? parseInt(req.get("max_children"), "max_children", 0, 20)
                    : room.getMaxChildren();
            int adults = req.get("max_adults") != null
                    ? parseInt(req.get("max_adults"), "max_adults", 1, 30)
                    : Math.max(1, room.getMaxGuests() - room.getMaxChildren());
            room.setMaxChildren(children);
            room.setMaxGuests(adults + children);
        } else if (req.get("max_guests") != null) {
            room.setMaxGuests(parseInt(req.get("max_guests"), "max_guests", 1, 50));
            room.setMaxChildren(Math.min(room.getMaxChildren(), room.getMaxGuests() - 1));
        }
    }

    /** What the edit form needs. No stock photo here, or saving the form would store it. */
    private Map<String, Object> toManagerMap(Room room) {
        Map<String, Object> map = hotelService.toRoomMap(room);
        if (roomRepository.findImageUrlsByRoomId(room.getId()).isEmpty()) {
            map.put("main_image", null);
            map.put("images", List.of());
        }
        return map;
    }

    private static Object first(Map<String, Object> req, String... keys) {
        for (String key : keys) {
            if (req.get(key) != null) return req.get(key);
        }
        return null;
    }

    private static String text(Map<String, Object> req, String key, int max, String whenBlank) {
        Object raw = req.get(key);
        String value = raw == null ? "" : String.valueOf(raw).trim();
        if (value.length() > max) {
            throw badRequest(key + " must be at most " + max + " characters");
        }
        return value.isEmpty() ? whenBlank : value;
    }

    private static BigDecimal parsePrice(Object raw) {
        BigDecimal price;
        try {
            price = new BigDecimal(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw badRequest("Invalid price per night");
        }
        // The scale check comes first: rounding a number like 1e-900000000 would be very slow.
        if (Math.abs((long) price.scale()) <= 20 && price.compareTo(MAX_ROOM_PRICE) <= 0) {
            BigDecimal rounded = price.setScale(2, RoundingMode.HALF_UP);
            if (rounded.signum() > 0) {
                return rounded;
            }
        }
        throw badRequest("Price per night must be more than 0 and at most 1,000,000");
    }

    private static int parseInt(Object raw, String field, int min, int max) {
        int value;
        try {
            value = Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw badRequest(field + " must be a whole number");
        }
        if (value < min || value > max) {
            throw badRequest(field + " must be between " + min + " and " + max);
        }
        return value;
    }

    /** The form sends 1 and 0, other callers true and false. */
    private static boolean parseBoolean(Object raw) {
        String value = String.valueOf(raw).trim();
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    /** Accepts a list, or the comma-separated text the form uses for custom features. */
    private static List<String> parseFeatures(Object raw) {
        Collection<?> items = raw instanceof Collection<?> list ? list : Arrays.asList(String.valueOf(raw).split(","));
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (Object item : items) {
            String value = item == null ? "" : String.valueOf(item).trim();
            if (value.length() > MAX_FEATURE_LENGTH) {
                throw badRequest("Each feature must be at most " + MAX_FEATURE_LENGTH + " characters");
            }
            if (!value.isEmpty()) result.add(value);
        }
        if (result.size() > MAX_FEATURES) {
            throw badRequest("At most " + MAX_FEATURES + " features are allowed");
        }
        return new ArrayList<>(result);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
