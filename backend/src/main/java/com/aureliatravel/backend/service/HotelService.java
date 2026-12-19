package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manages public hotel discovery, faceted filtering, room inventory, and manager onboarding.
 */
@Service
public class HotelService {

    /** NS-28: image URL allow-list; defaults apply when not injected (unit tests). */
    private ImageUrlPolicy imageUrlPolicy = ImageUrlPolicy.defaults();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setImageUrlPolicy(ImageUrlPolicy imageUrlPolicy) {
        this.imageUrlPolicy = imageUrlPolicy;
    }

    private final HotelRepository hotelRepository;
    private final HotelImageRepository hotelImageRepository;
    private final RoomRepository roomRepository;
    private final RoomAvailabilityRepository availabilityRepository;
    private final AmenityRepository amenityRepository;

    public HotelService(
            HotelRepository hotelRepository,
            HotelImageRepository hotelImageRepository,
            RoomRepository roomRepository,
            RoomAvailabilityRepository availabilityRepository,
            AmenityRepository amenityRepository
    ) {
        this.hotelRepository = hotelRepository;
        this.hotelImageRepository = hotelImageRepository;
        this.roomRepository = roomRepository;
        this.availabilityRepository = availabilityRepository;
        this.amenityRepository = amenityRepository;
    }

    public List<Map<String, Object>> searchHotels(String city, String propertyType, BigDecimal minPrice, BigDecimal maxPrice) {
        List<Hotel> hotels = hotelRepository.searchApproved(city, propertyType);
        return hotels.stream()
                .map(this::toHotelSummary)
                .filter(h -> {
                    BigDecimal min = (BigDecimal) h.get("min_price");
                    if (minPrice != null && min.compareTo(minPrice) < 0) return false;
                    if (maxPrice != null && maxPrice.compareTo(BigDecimal.ZERO) > 0 && min.compareTo(maxPrice) > 0) return false;
                    return true;
                })
                .toList();
    }

    public List<Map<String, Object>> topRatedHotels() {
        return hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved").stream()
                .map(this::toHotelSummary)
                .toList();
    }

    public List<Map<String, Object>> newestHotels() {
        return hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved").stream()
                .sorted(Comparator.comparing(Hotel::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::toHotelSummary)
                .toList();
    }

    public static final Set<String> HOTEL_STATUSES = Set.of("pending", "approved", "rejected");

    /**
     * Public hotel page. Pending, rejected or deactivated hotels are visible only to their own
     * manager and admins; everyone else gets 404 (NS-24).
     */
    public Map<String, Object> getHotelDetails(Long id, AuthUserPrincipal principal) {
        Hotel hotel = findVisibleHotel(id, principal);
        Map<String, Object> map = toHotelSummary(hotel);
        map.put("rooms", activeRooms(id));
        return map;
    }

    public List<Map<String, Object>> getRoomsByHotel(Long hotelId, AuthUserPrincipal principal) {
        findVisibleHotel(hotelId, principal);
        return activeRooms(hotelId);
    }

    private List<Map<String, Object>> activeRooms(Long hotelId) {
        return roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(hotelId).stream()
                .map(this::toRoomMap)
                .toList();
    }

    private Hotel findVisibleHotel(Long id, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (!isPubliclyVisible(hotel) && !canManage(hotel, principal)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found");
        }
        return hotel;
    }

    public static boolean isPubliclyVisible(Hotel hotel) {
        return Boolean.TRUE.equals(hotel.getIsActive()) && "approved".equalsIgnoreCase(hotel.getStatus());
    }

    /** Owner of the hotel or an admin. Every hotel/room mutation must pass this check. */
    public static boolean canManage(Hotel hotel, AuthUserPrincipal principal) {
        return principal != null && (principal.isAdmin() || Objects.equals(hotel.getManagerId(), principal.getId()));
    }

    /** Admin moderation: the only way a manager-created hotel becomes public (NS-24). */
    @Transactional
    public Map<String, Object> updateHotelStatus(Long id, String requestedStatus) {
        String status = requestedStatus == null ? "" : requestedStatus.trim().toLowerCase();
        if (!HOTEL_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Status must be one of pending, approved, rejected");
        }
        Hotel hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        hotel.setStatus(status);
        hotel = hotelRepository.save(hotel);
        return Map.of("success", true, "data", toHotelSummary(hotel));
    }

    private Map<String, Object> toRoomMap(Room r) {
        List<String> imgUrls = roomRepository.findImageUrlsByRoomId(r.getId());
        if (imgUrls.isEmpty()) {
            imgUrls = List.of("https://images.unsplash.com/photo-1611892440504-42a792e24d32?auto=format&fit=crop&w=1000&q=80");
        }
        List<Map<String, Object>> imgObjects = imgUrls.stream()
                .map(u -> Map.<String, Object>of("url", u, "image_url", u))
                .toList();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", r.getId());
        map.put("hotel_id", r.getHotelId());
        map.put("name", r.getName());
        map.put("title", r.getName());
        map.put("room_type", r.getRoomType());
        map.put("description", r.getDescription());
        map.put("price_per_night", r.getPricePerNight());
        map.put("base_price_per_night", r.getPricePerNight());
        map.put("pricePerNight", r.getPricePerNight());
        map.put("max_guests", r.getMaxGuests());
        map.put("capacity", r.getMaxGuests());
        map.put("total_quantity", r.getTotalQuantity());
        map.put("bed_type", r.getBedType());
        map.put("size_sqm", r.getSizeSqm());
        map.put("bathroom_type", r.getBathroomType());
        map.put("custom_features", r.getCustomFeatures());
        map.put("room_amenities", r.getRoomAmenities());
        map.put("bathroom_amenities", r.getBathroomAmenities());
        map.put("is_active", r.getIsActive());
        map.put("isActive", r.getIsActive());
        map.put("main_image", imgUrls.get(0));
        map.put("images", imgObjects);
        return map;
    }

    public List<Map<String, Object>> getManagerHotels(AuthUserPrincipal principal) {
        return getHotelsByManagerId(principal.getId());
    }

    public List<Map<String, Object>> getHotelsByManagerId(Long managerId) {
        return hotelRepository.findByManagerIdOrderByCreatedAtDesc(managerId).stream()
                .map(this::toHotelSummary)
                .toList();
    }

    @Transactional
    public Map<String, Object> createHotel(Map<String, Object> req, AuthUserPrincipal principal) {
        Hotel hotel = new Hotel();
        hotel.setManagerId(principal != null ? principal.getId() : null);
        applyHotelFields(hotel, req);
        hotel.setStatus(principal != null && principal.isAdmin() ? "approved" : "pending");
        hotel = hotelRepository.save(hotel);

        if (req.get("images") instanceof List<?> imgs) {
            saveImages(hotel.getId(), readImageUrls(imgs, Set.of()));
        }
        return Map.of("success", true, "data", toHotelSummary(hotel), "id", hotel.getId());
    }

    @Transactional
    public Map<String, Object> updateHotel(Long id, Map<String, Object> req, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (!canManage(hotel, principal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of hotel");
        }
        applyHotelFields(hotel, req);
        hotel = hotelRepository.save(hotel);
        // The photo list is replaced only when the request carries one; a publish toggle doesn't.
        if (req.get("images") instanceof List<?> imgs) {
            Set<String> alreadyStored = hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(id).stream()
                    .map(HotelImage::getImageUrl)
                    .collect(Collectors.toSet());
            List<String> urls = readImageUrls(imgs, alreadyStored);
            hotelImageRepository.deleteByHotelId(id);
            saveImages(id, urls);
        }
        return Map.of("success", true, "data", toHotelSummary(hotel));
    }

    /**
     * Reads photo URLs from a request, cover photo first. New URLs must pass the image host rules
     * (NS-28); URLs this hotel already has are kept so an old photo doesn't block an unrelated edit.
     */
    private List<String> readImageUrls(List<?> images, Set<String> alreadyStored) {
        LinkedHashSet<String> covers = new LinkedHashSet<>();
        LinkedHashSet<String> others = new LinkedHashSet<>();
        for (Object image : images) {
            Object raw = image;
            boolean cover = false;
            if (image instanceof Map<?, ?> m) {
                raw = m.get("image_url") != null ? m.get("image_url") : m.get("url");
                cover = Boolean.TRUE.equals(m.get("isPrimary")) || Boolean.TRUE.equals(m.get("is_primary"));
            }
            String url = raw == null ? null : String.valueOf(raw).trim();
            if (url == null || !alreadyStored.contains(url)) {
                url = imageUrlPolicy.requireAllowed(url, "Hotel image");
            }
            if (url != null) {
                (cover ? covers : others).add(url);
            }
        }
        covers.addAll(others);
        if (covers.size() > MAX_HOTEL_IMAGES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A hotel can have at most " + MAX_HOTEL_IMAGES + " images");
        }
        return List.copyOf(covers);
    }

    private void saveImages(Long hotelId, List<String> urls) {
        for (int i = 0; i < urls.size(); i++) {
            HotelImage img = new HotelImage();
            img.setHotelId(hotelId);
            img.setImageUrl(urls.get(i));
            img.setIsPrimary(i == 0);
            img.setDisplayOrder(i);
            hotelImageRepository.save(img);
        }
    }

    @Transactional
    public void deleteHotel(Long id, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (principal == null || (!principal.isAdmin() && !Objects.equals(hotel.getManagerId(), principal.getId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of hotel");
        }
        hotel.setIsActive(false);
        hotelRepository.save(hotel);
    }

    static final BigDecimal MAX_ROOM_PRICE = new BigDecimal("1000000");
    static final int MAX_DESCRIPTION_LENGTH = 5000;
    static final int MAX_HOTEL_IMAGES = 30;

    /**
     * Adds a room to a hotel the caller manages (NS-04). Numbers are range-checked and the
     * description is reduced to a small set of formatting tags, so it can't carry script (NS-05).
     */
    @Transactional
    public Room createRoom(Long hotelId, Map<String, Object> req, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (!canManage(hotel, principal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of hotel");
        }

        BigDecimal price = parseDecimal(req.getOrDefault("price_per_night", "95.00"), "price_per_night");
        if (price.signum() <= 0 || price.compareTo(MAX_ROOM_PRICE) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "price_per_night must be between 0 and 1,000,000");
        }
        int maxGuests = parseIntInRange(req.getOrDefault("max_guests", 2), "max_guests", 1, 50);
        int quantity = parseIntInRange(req.getOrDefault("total_quantity", 5), "total_quantity", 1, 500);
        String name = String.valueOf(req.getOrDefault("name", "Deluxe Suite")).trim();
        if (name.isBlank() || name.length() > 150) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name must be 1-150 characters");
        }

        Room room = new Room();
        room.setHotelId(hotel.getId());
        room.setName(name);
        room.setRoomType(truncate(String.valueOf(req.getOrDefault("room_type", "Deluxe")), 80));
        room.setDescription(sanitizeRichText(req.get("description")));
        room.setPricePerNight(price);
        room.setMaxGuests(maxGuests);
        room.setTotalQuantity(quantity);
        room = roomRepository.save(room);

        LocalDate today = LocalDate.now();
        List<RoomAvailability> calendar = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            RoomAvailability slot = new RoomAvailability();
            slot.setRoomId(room.getId());
            slot.setAvailableDate(today.plusDays(i));
            slot.setAvailableQuantity(room.getTotalQuantity());
            calendar.add(slot);
        }
        availabilityRepository.saveAll(calendar);
        return room;
    }

    public Object listAmenities(boolean grouped) {
        List<Amenity> all = amenityRepository.findAll();
        if (!grouped) {
            return all;
        }
        Map<String, List<Amenity>> byCat = new LinkedHashMap<>();
        for (Amenity a : all) {
            String cat = (a.getCategory() != null && !a.getCategory().isBlank()) ? a.getCategory() : "General";
            byCat.computeIfAbsent(cat, k -> new ArrayList<>()).add(a);
        }
        return byCat;
    }

    public Map<String, Object> toHotelSummary(Hotel h) {
        List<Room> rooms = roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(h.getId());
        List<HotelImage> images = hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(h.getId());
        List<String> amenities = amenityRepository.findNamesByHotelId(h.getId());
        BigDecimal minPrice = rooms.isEmpty() ? new BigDecimal("85.00") : rooms.get(0).getPricePerNight();
        String primaryImage = images.isEmpty()
                ? "https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1000&q=80"
                : images.get(0).getImageUrl();

        List<Map<String, Object>> imageList = images.isEmpty()
                ? List.of(Map.of("image_url", primaryImage, "url", primaryImage, "is_primary", true))
                : images.stream().map(img -> {
                    Map<String, Object> im = new LinkedHashMap<>();
                    im.put("id", img.getId());
                    im.put("image_url", img.getImageUrl());
                    im.put("url", img.getImageUrl());
                    im.put("is_primary", img.getIsPrimary());
                    return im;
                }).toList();

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", h.getId());
        map.put("manager_id", h.getManagerId());
        map.put("name", h.getName());
        map.put("city", h.getCity());
        map.put("district", h.getDistrict());
        map.put("province", h.getProvince());
        map.put("country", "Sri Lanka");
        map.put("address", h.getAddress());
        map.put("address_line_1", h.getAddress());
        map.put("location", h.getCity() + ", Sri Lanka");
        map.put("description", h.getDescription());
        map.put("property_type", h.getPropertyType());
        map.put("star_rating", h.getStarRating());
        map.put("latitude", h.getLatitude());
        map.put("longitude", h.getLongitude());
        map.put("rating", h.getRating());
        map.put("rating_average", h.getRating());
        map.put("review_count", h.getReviewCount());
        map.put("total_reviews", h.getReviewCount());
        map.put("min_price", minPrice);
        map.put("price", minPrice);
        map.put("price_per_night", minPrice);
        map.put("price_per_night_from", minPrice);
        map.put("base_price_per_night", minPrice);
        map.put("image_url", primaryImage);
        map.put("imageUrl", primaryImage);
        map.put("main_image", primaryImage);
        map.put("images", imageList);
        map.put("amenities", amenities);
        map.put("status", h.getStatus());
        map.put("is_active", h.getIsActive());
        map.put("commission_rate", h.getCommissionRate());
        return map;
    }

    /** Keeps basic formatting (bold, lists, links with safe protocols); drops scripts, styles and event handlers. */
    static String sanitizeRichText(Object raw) {
        if (raw == null) return "";
        String text = String.valueOf(raw);
        if (text.length() > MAX_DESCRIPTION_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "description must be at most " + MAX_DESCRIPTION_LENGTH + " characters");
        }
        return Jsoup.clean(text, Safelist.basic());
    }

    private static BigDecimal parseDecimal(Object raw, String field) {
        try {
            return new BigDecimal(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid number for " + field);
        }
    }

    private static int parseIntInRange(Object raw, String field, int min, int max) {
        int value;
        try {
            value = Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid integer for " + field);
        }
        if (value < min || value > max) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be between " + min + " and " + max);
        }
        return value;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private void applyHotelFields(Hotel h, Map<String, Object> req) {
        if (req.get("name") != null) h.setName(String.valueOf(req.get("name")));
        if (req.get("city") != null) h.setCity(String.valueOf(req.get("city")));
        if (req.get("district") != null) h.setDistrict(String.valueOf(req.get("district")));
        // The dashboard form sends state and address_line_1; both used to be dropped silently.
        Object province = req.get("province") != null ? req.get("province") : req.get("state");
        if (province != null) h.setProvince(String.valueOf(province));
        Object address = req.get("address") != null ? req.get("address") : req.get("address_line_1");
        if (address != null) h.setAddress(String.valueOf(address));
        if (req.get("description") != null) h.setDescription(String.valueOf(req.get("description")));
        if (req.get("property_type") != null) h.setPropertyType(String.valueOf(req.get("property_type")));
        if (req.get("star_rating") != null) h.setStarRating(Integer.parseInt(String.valueOf(req.get("star_rating"))));
        if (req.get("latitude") != null) h.setLatitude(new BigDecimal(String.valueOf(req.get("latitude"))));
        if (req.get("longitude") != null) h.setLongitude(new BigDecimal(String.valueOf(req.get("longitude"))));
        Object activeVal = req.containsKey("is_active") ? req.get("is_active") : req.get("isActive");
        if (activeVal != null) {
            h.setIsActive(Boolean.parseBoolean(String.valueOf(activeVal)));
        }
    }
}
