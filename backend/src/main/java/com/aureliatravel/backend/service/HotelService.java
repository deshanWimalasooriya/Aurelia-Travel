package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static com.aureliatravel.backend.service.RequestFields.*;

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

    /** Summaries of these hotels in the given order, without any that aren't public (any more). */
    public List<Map<String, Object>> publicSummaries(List<Long> hotelIds) {
        Map<Long, Hotel> byId = hotelRepository.findAllById(hotelIds).stream()
                .filter(HotelService::isPubliclyVisible)
                .collect(Collectors.toMap(Hotel::getId, h -> h));
        return hotelIds.stream().map(byId::get).filter(Objects::nonNull).map(this::toHotelSummary).toList();
    }

    public static final Set<String> HOTEL_STATUSES = Set.of("pending", "approved", "rejected");

    /**
     * Public hotel page. Pending, rejected or deactivated hotels are visible only to their own
     * manager and admins; everyone else gets 404 (NS-24).
     */
    public Map<String, Object> getHotelDetails(Long id, AuthUserPrincipal principal) {
        Hotel hotel = findVisibleHotel(id, principal);
        Map<String, Object> map = toHotelDetails(hotel);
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
        return Map.of("success", true, "data", toHotelDetails(hotel));
    }

    Map<String, Object> toRoomMap(Room r) {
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
        int children = r.getMaxChildren() != null ? r.getMaxChildren() : 0;
        map.put("max_children", children);
        map.put("max_adults", Math.max(1, (r.getMaxGuests() != null ? r.getMaxGuests() : 2) - children));
        map.put("view_type", r.getViewType());
        map.put("has_breakfast", r.getHasBreakfast());
        map.put("is_refundable", r.getIsRefundable());
        map.put("smoking_allowed", r.getSmokingAllowed());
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
                .map(this::toHotelDetails)
                .toList();
    }

    @Transactional
    public Map<String, Object> createHotel(Map<String, Object> req, AuthUserPrincipal principal) {
        Hotel hotel = new Hotel();
        hotel.setManagerId(principal != null ? principal.getId() : null);
        applyHotelFields(hotel, req);
        List<Long> amenityIds = applyAmenities(hotel, req);
        hotel.setStatus(principal != null && principal.isAdmin() ? "approved" : "pending");
        hotel = hotelRepository.save(hotel);
        linkAmenities(hotel.getId(), amenityIds);

        if (req.get("images") instanceof List<?> imgs) {
            saveImages(hotel.getId(), imageUrlPolicy.readPhotoList(imgs, Set.of(), "Hotel image"));
        }
        return Map.of("success", true, "data", toHotelDetails(hotel), "id", hotel.getId());
    }

    @Transactional
    public Map<String, Object> updateHotel(Long id, Map<String, Object> req, AuthUserPrincipal principal) {
        Hotel hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        if (!canManage(hotel, principal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of hotel");
        }
        applyHotelFields(hotel, req);
        List<Long> amenityIds = applyAmenities(hotel, req);
        hotel = hotelRepository.save(hotel);
        if (amenityIds != null) {
            amenityRepository.unlinkAll(id);
            linkAmenities(id, amenityIds);
        }
        // The photo list is replaced only when the request carries one; a publish toggle doesn't.
        if (req.get("images") instanceof List<?> imgs) {
            Set<String> alreadyStored = hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(id).stream()
                    .map(HotelImage::getImageUrl)
                    .collect(Collectors.toSet());
            List<String> urls = imageUrlPolicy.readPhotoList(imgs, alreadyStored, "Hotel image");
            hotelImageRepository.deleteByHotelId(id);
            saveImages(id, urls);
        }
        return Map.of("success", true, "data", toHotelDetails(hotel));
    }

    /**
     * Splits the requested amenities into ids from the shared list (returned, to be linked after
     * the hotel is saved) and names the manager typed in (kept on this hotel only). Returns null
     * when the request doesn't mention amenities, so a publish toggle leaves them alone.
     */
    private List<Long> applyAmenities(Hotel hotel, Map<String, Object> req) {
        if (!(req.get("amenities") instanceof List<?> items)) return null;
        Map<Long, Amenity> byId = new HashMap<>();
        Map<String, Long> idByName = new HashMap<>();
        for (Amenity a : amenityRepository.findAll()) {
            byId.put(a.getId(), a);
            idByName.put(a.getName().toLowerCase(Locale.ROOT), a.getId());
        }
        Set<Long> ids = new LinkedHashSet<>();
        Map<String, String> custom = new LinkedHashMap<>();
        for (Object item : items) {
            if (item instanceof Number number) {
                if (!byId.containsKey(number.longValue())) {
                    throw badRequest("Unknown amenity");
                }
                ids.add(number.longValue());
                continue;
            }
            String name = item == null ? "" : String.valueOf(item).trim();
            if (name.isEmpty()) continue;
            if (name.length() > MAX_AMENITY_LENGTH) {
                throw badRequest("Each amenity must be at most " + MAX_AMENITY_LENGTH + " characters");
            }
            String key = name.toLowerCase(Locale.ROOT);
            if (idByName.containsKey(key)) ids.add(idByName.get(key));
            else custom.putIfAbsent(key, name);
        }
        if (custom.size() > MAX_CUSTOM_AMENITIES) {
            throw badRequest("At most " + MAX_CUSTOM_AMENITIES + " custom amenities are allowed");
        }
        hotel.setCustomAmenities(new ArrayList<>(custom.values()));
        return new ArrayList<>(ids);
    }

    private void linkAmenities(Long hotelId, List<Long> amenityIds) {
        if (amenityIds != null) {
            amenityIds.forEach(amenityId -> amenityRepository.link(hotelId, amenityId));
        }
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

    static final int MAX_DESCRIPTION_LENGTH = 5000;
    private static final int MAX_AMENITY_LENGTH = 60;
    private static final int MAX_CUSTOM_AMENITIES = 20;
    private static final BigDecimal MAX_DEPOSIT = new BigDecimal("100000");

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
        List<String> amenities = new ArrayList<>(amenityRepository.findNamesByHotelId(h.getId()));
        if (h.getCustomAmenities() != null) amenities.addAll(h.getCustomAmenities());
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
        return map;
    }

    /**
     * The summary plus contact details and policies, for a single hotel's page and for the people
     * who manage it. Search results leave these out, so contacts can't be collected in bulk.
     */
    public Map<String, Object> toHotelDetails(Hotel h) {
        Map<String, Object> map = toHotelSummary(h);
        map.put("postal_code", h.getPostalCode());
        map.put("email", h.getEmail());
        map.put("phone", h.getPhone());
        map.put("website", h.getWebsite());
        map.put("check_in_time", h.getCheckInTime());
        map.put("check_out_time", h.getCheckOutTime());
        map.put("cancellation_policy_hours", h.getCancellationPolicyHours());
        map.put("pets_allowed", h.getPetsAllowed());
        map.put("smoking_allowed", h.getSmokingAllowed());
        map.put("parties_allowed", h.getPartiesAllowed());
        map.put("min_age", h.getMinAge());
        map.put("damage_deposit", h.getDamageDeposit());
        map.put("services", h.getServices());
        map.put("languages", h.getLanguages());
        map.put("accepted_payments", h.getAcceptedPayments());
        // Stored as a list of rules; the forms edit them as text, one rule per line.
        map.put("custom_rules", h.getCustomRules() == null ? "" : String.join("\n", h.getCustomRules()));
        return map;
    }

    /** Keeps basic formatting (bold, lists, links with safe protocols); drops scripts, styles and event handlers. */
    static String sanitizeRichText(Object raw) {
        if (raw == null) return "";
        String text = String.valueOf(raw);
        if (text.length() > MAX_DESCRIPTION_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "description must be at most " + MAX_DESCRIPTION_LENGTH + " characters");
        }
        // The editor wraps each new line in a div. Pretty printing is off so plain-text line breaks survive.
        return Jsoup.clean(text, "", Safelist.basic().addTags("div"), new Document.OutputSettings().prettyPrint(false));
    }

    /** A description without its formatting, for places that show plain text. */
    static String plainText(String richText) {
        return richText == null ? null : Jsoup.parse(richText).text();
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
        if (req.get("description") != null) h.setDescription(sanitizeRichText(req.get("description")));
        if (req.get("property_type") != null) h.setPropertyType(String.valueOf(req.get("property_type")));
        if (req.get("star_rating") != null) h.setStarRating(parseInt(req.get("star_rating"), "star_rating", 1, 5));
        if (req.get("latitude") != null) h.setLatitude(new BigDecimal(String.valueOf(req.get("latitude"))));
        if (req.get("longitude") != null) h.setLongitude(new BigDecimal(String.valueOf(req.get("longitude"))));
        Object activeVal = req.containsKey("is_active") ? req.get("is_active") : req.get("isActive");
        if (activeVal != null) {
            h.setIsActive(Boolean.parseBoolean(String.valueOf(activeVal)));
        }
        applyContactAndPolicies(h, req);
    }

    /** Only fields present in the request change; contact details can be cleared with a blank value. */
    private static void applyContactAndPolicies(Hotel h, Map<String, Object> req) {
        if (req.containsKey("postal_code")) h.setPostalCode(text(req, "postal_code", 20, null));
        if (req.containsKey("email")) h.setEmail(email(req, "email"));
        if (req.containsKey("phone")) h.setPhone(phone(req, "phone"));
        if (req.containsKey("website")) h.setWebsite(website(req, "website"));
        if (req.get("check_in_time") != null) h.setCheckInTime(time(req, "check_in_time", "14:00"));
        if (req.get("check_out_time") != null) h.setCheckOutTime(time(req, "check_out_time", "11:00"));
        if (req.get("cancellation_policy_hours") != null) {
            h.setCancellationPolicyHours(parseInt(req.get("cancellation_policy_hours"), "Cancellation window", 0, 720));
        }
        if (req.get("pets_allowed") != null) h.setPetsAllowed(parseBoolean(req.get("pets_allowed")));
        if (req.get("smoking_allowed") != null) h.setSmokingAllowed(parseBoolean(req.get("smoking_allowed")));
        if (req.get("parties_allowed") != null) h.setPartiesAllowed(parseBoolean(req.get("parties_allowed")));
        if (req.get("min_age") != null) h.setMinAge(parseInt(req.get("min_age"), "Minimum age", 18, 99));
        if (req.get("damage_deposit") != null) {
            h.setDamageDeposit(parseAmount(req.get("damage_deposit"), "Damage deposit", MAX_DEPOSIT));
        }
        if (req.get("services") != null) h.setServices(parseList(req.get("services"), ",", "services", 40, 80));
        if (req.get("languages") != null) h.setLanguages(parseList(req.get("languages"), ",", "languages", 40, 80));
        if (req.get("accepted_payments") != null) {
            h.setAcceptedPayments(parseList(req.get("accepted_payments"), ",", "accepted payments", 40, 80));
        }
        if (req.get("custom_rules") != null) {
            h.setCustomRules(parseList(req.get("custom_rules"), "\\R", "custom rules", 30, 500));
        }
    }
}
