package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Manages public hotel discovery, faceted filtering, room inventory, and manager onboarding.
 */
@Service
public class HotelService {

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

    public Map<String, Object> getHotelDetails(Long id) {
        Hotel hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        Map<String, Object> map = toHotelSummary(hotel);
        map.put("rooms", getRoomsByHotel(id));
        return map;
    }

    public List<Map<String, Object>> getRoomsByHotel(Long hotelId) {
        return roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(hotelId).stream()
                .map(this::toRoomMap)
                .toList();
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
            int idx = 0;
            for (Object imgObj : imgs) {
                String url = imgObj instanceof Map<?, ?> m
                        ? String.valueOf(m.get("image_url") != null ? m.get("image_url") : m.get("url"))
                        : String.valueOf(imgObj);
                HotelImage img = new HotelImage();
                img.setHotelId(hotel.getId());
                img.setImageUrl(url);
                img.setIsPrimary(idx == 0);
                img.setDisplayOrder(idx++);
                hotelImageRepository.save(img);
            }
        }
        return Map.of("success", true, "data", toHotelSummary(hotel), "id", hotel.getId());
    }

    @Transactional
    public Map<String, Object> updateHotel(Long id, Map<String, Object> req, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (principal != null && !principal.isAdmin() && !Objects.equals(hotel.getManagerId(), principal.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of hotel");
        }
        applyHotelFields(hotel, req);
        hotel = hotelRepository.save(hotel);
        return Map.of("success", true, "data", toHotelSummary(hotel));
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

    @Transactional
    public Room createRoom(Long hotelId, Map<String, Object> req) {
        Room room = new Room();
        room.setHotelId(hotelId);
        room.setName(String.valueOf(req.getOrDefault("name", "Deluxe Suite")));
        room.setRoomType(String.valueOf(req.getOrDefault("room_type", "Deluxe")));
        room.setDescription(req.get("description") != null ? String.valueOf(req.get("description")) : "");
        room.setPricePerNight(new BigDecimal(String.valueOf(req.getOrDefault("price_per_night", "95.00"))));
        room.setMaxGuests(Integer.parseInt(String.valueOf(req.getOrDefault("max_guests", 2))));
        room.setTotalQuantity(Integer.parseInt(String.valueOf(req.getOrDefault("total_quantity", 5))));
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

    private void applyHotelFields(Hotel h, Map<String, Object> req) {
        if (req.get("name") != null) h.setName(String.valueOf(req.get("name")));
        if (req.get("city") != null) h.setCity(String.valueOf(req.get("city")));
        if (req.get("district") != null) h.setDistrict(String.valueOf(req.get("district")));
        if (req.get("province") != null) h.setProvince(String.valueOf(req.get("province")));
        if (req.get("address") != null) h.setAddress(String.valueOf(req.get("address")));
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
