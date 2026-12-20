package com.aureliatravel.backend.service;

import com.aureliatravel.backend.client.MlServiceClient;
import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.HotelImage;
import com.aureliatravel.backend.entity.Room;
import com.aureliatravel.backend.entity.TouristPlace;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;

/**
 * Orchestrates Smart Plan surprise generation, Dijkstra recalculation, extensions,
 * and personalized swap alternatives via Python FastAPI with Java Dijkstra fallback.
 */
@Service
public class SmartPlanService {

    private static final Logger log = LoggerFactory.getLogger(SmartPlanService.class);

    private static final Set<String> HILL_CITIES = Set.of(
            "kandy", "ella", "nuwara eliya", "badulla", "matale", "hanthana"
    );

    private static final Map<String, double[]> HUB_COORDS = Map.of(
            "Colombo", new double[]{6.9271, 79.8612},
            "Kandy", new double[]{7.2906, 80.6337},
            "Ella", new double[]{6.8667, 81.0466},
            "Galle", new double[]{6.0535, 80.2210},
            "Sigiriya", new double[]{7.9570, 80.7603},
            "Mirissa", new double[]{5.9483, 80.4716},
            "Nuwara Eliya", new double[]{6.9497, 80.7891}
    );

    private final MlServiceClient mlServiceClient;
    private final HotelRepository hotelRepository;
    private final HotelImageRepository hotelImageRepository;
    private final RoomRepository roomRepository;
    private final AmenityRepository amenityRepository;
    private final TouristPlaceRepository placeRepository;
    private final UserBehaviorMonitorService behaviorMonitorService;

    public SmartPlanService(
            MlServiceClient mlServiceClient,
            HotelRepository hotelRepository,
            HotelImageRepository hotelImageRepository,
            RoomRepository roomRepository,
            AmenityRepository amenityRepository,
            TouristPlaceRepository placeRepository,
            UserBehaviorMonitorService behaviorMonitorService
    ) {
        this.mlServiceClient = mlServiceClient;
        this.hotelRepository = hotelRepository;
        this.hotelImageRepository = hotelImageRepository;
        this.roomRepository = roomRepository;
        this.amenityRepository = amenityRepository;
        this.placeRepository = placeRepository;
        this.behaviorMonitorService = behaviorMonitorService;
    }

    public Map<String, Object> generatePlan(Map<String, Object> req, AuthUserPrincipal principal) {
        Map<String, Object> normalized = normalizeRequest(req, principal);
        try {
            Map<String, Object> mlResp = mlServiceClient.planTrip(normalized);
            if (mlResp != null && !mlResp.isEmpty()) {
                mlResp.putIfAbsent("success", true);
                mlResp.putIfAbsent("engine", "ml-fastapi");
                return mlResp;
            }
        } catch (Exception ex) {
            log.warn("ML service unavailable during generatePlan, engaging Java Dijkstra + preference fallback: {}", ex.getMessage());
        }
        return buildDatabaseFallbackTrip(normalized);
    }

    public Map<String, Object> extendPlan(Map<String, Object> req, AuthUserPrincipal principal) {
        Map<String, Object> normalized = normalizeRequest(req, principal);
        try {
            Map<String, Object> mlResp = mlServiceClient.extendTrip(normalized);
            if (mlResp != null && !mlResp.isEmpty()) {
                mlResp.putIfAbsent("success", true);
                mlResp.putIfAbsent("engine", "ml-fastapi");
                return mlResp;
            }
        } catch (Exception ex) {
            log.warn("ML service unavailable during extendPlan, engaging DB heuristic fallback: {}", ex.getMessage());
        }
        return buildDatabaseExtensionFallback(normalized);
    }

    public Map<String, Object> recalculateItinerary(Map<String, Object> req) {
        try {
            Map<String, Object> mlResp = mlServiceClient.recalculateTrip(req);
            if (mlResp != null && !mlResp.isEmpty()) {
                mlResp.putIfAbsent("success", true);
                mlResp.putIfAbsent("engine", "dijkstra-recalculator");
                return mlResp;
            }
        } catch (Exception ex) {
            log.warn("ML service unavailable during recalculateTrip, engaging Java Dijkstra fallback: {}", ex.getMessage());
        }
        return recalculateWithJavaDijkstra(req);
    }

    public Map<String, Object> getAlternatives(String city, String type, List<Long> excludeIds, BigDecimal maxPrice) {
        Set<Long> excluded = excludeIds != null ? new HashSet<>(excludeIds) : Set.of();

        if ("hotel".equalsIgnoreCase(type)) {
            List<Hotel> hotels = (city != null && !city.isBlank())
                    ? hotelRepository.findByCityIgnoreCaseAndIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc(city, "approved")
                    : hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved");

            hotels = hotels.stream().filter(h -> !excluded.contains(h.getId())).filter(this::hasRooms).toList();
            if (hotels.size() < MIN_ALTERNATIVES) {
                hotels = withNearest(hotels, Hotel::getId, city,
                        hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved").stream()
                                .filter(h -> !excluded.contains(h.getId())).filter(this::hasRooms).toList(),
                        h -> new double[]{h.getLatitude().doubleValue(), h.getLongitude().doubleValue()});
            }

            List<Map<String, Object>> results = hotels.stream()
                    .map(h -> {
                        List<HotelImage> imgs = hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(h.getId());
                        List<String> amenities = amenityRepository.findNamesByHotelId(h.getId());
                        BigDecimal price = lowestPrice(h);
                        String imgUrl = imgs.isEmpty()
                                ? "https://images.unsplash.com/photo-1566073771259-6a8506099945?w=800"
                                : imgs.get(0).getImageUrl();

                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("id", h.getId());
                        item.put("reference_id", h.getId());
                        item.put("type", "hotel");
                        item.put("name", h.getName());
                        item.put("title", h.getName());
                        item.put("city", h.getCity());
                        item.put("otherCity", isOtherCity(city, h.getCity()));
                        item.put("address", h.getAddress());
                        item.put("starRating", h.getStarRating());
                        item.put("star_rating", h.getStarRating());
                        item.put("tier", hotelTier(h, price));
                        item.put("amenities", amenities);
                        item.put("latitude", h.getLatitude());
                        item.put("longitude", h.getLongitude());
                        item.put("costUSD", price);
                        item.put("pricePerNight", price);
                        item.put("rating", h.getRating());
                        item.put("description", HotelService.plainText(h.getDescription()));
                        item.put("image_url", imgUrl);
                        return item;
                    })
                    .filter(m -> maxPrice == null || maxPrice.compareTo(BigDecimal.ZERO) <= 0
                            || ((BigDecimal) m.get("costUSD")).compareTo(maxPrice) <= 0)
                    .limit(6)
                    .toList();
            return Map.of("success", true, "data", results);
        }

        List<TouristPlace> places = (city != null && !city.isBlank())
                ? placeRepository.findByCityIgnoreCaseAndIsActiveTrueOrderByPopularityScoreDesc(city)
                : placeRepository.findByIsActiveTrueOrderByPopularityScoreDesc();

        places = places.stream().filter(p -> !excluded.contains(p.getId())).toList();
        if (places.size() < MIN_ALTERNATIVES) {
            places = withNearest(places, TouristPlace::getId, city,
                    placeRepository.findByIsActiveTrueOrderByPopularityScoreDesc().stream()
                            .filter(p -> !excluded.contains(p.getId())).toList(),
                    p -> new double[]{p.getLatitude().doubleValue(), p.getLongitude().doubleValue()});
        }

        List<Map<String, Object>> results = places.stream()
                .filter(p -> maxPrice == null || maxPrice.compareTo(BigDecimal.ZERO) <= 0
                        || p.getEntryFeeUsd().compareTo(maxPrice) <= 0)
                .limit(6)
                .map(p -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", p.getId());
                    item.put("reference_id", p.getId());
                    item.put("type", "place");
                    item.put("name", p.getName());
                    item.put("title", p.getName());
                    item.put("city", p.getCity());
                    item.put("otherCity", isOtherCity(city, p.getCity()));
                    item.put("category", p.getCategory());
                    item.put("latitude", p.getLatitude());
                    item.put("longitude", p.getLongitude());
                    item.put("costUSD", p.getEntryFeeUsd());
                    item.put("durationMins", p.getEstimatedDurationMins());
                    item.put("rating", p.getRating());
                    item.put("description", p.getDescription());
                    item.put("image_url", p.getImageUrl());
                    return item;
                })
                .toList();

        return Map.of("success", true, "data", results);
    }

    private static final int MIN_ALTERNATIVES = 4;

    /** The city's own entries first, then the others, nearest to the city first. */
    private <T> List<T> withNearest(List<T> own, Function<T, Long> id, String city, List<T> all, Function<T, double[]> position) {
        Set<Long> seen = new HashSet<>(own.stream().map(id).toList());
        List<T> others = new ArrayList<>(all.stream().filter(x -> !seen.contains(id.apply(x))).toList());
        double[] center = cityCenter(city);
        if (center != null) {
            others.sort(Comparator.comparingDouble(x -> {
                double[] at = position.apply(x);
                return estimateRoadKm(center[0], center[1], at[0], at[1], "");
            }));
        }
        List<T> merged = new ArrayList<>(own);
        merged.addAll(others);
        return merged;
    }

    private double[] cityCenter(String city) {
        if (city == null || city.isBlank()) return null;
        return HUB_COORDS.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(city.trim())).map(Map.Entry::getValue).findFirst()
                .orElseGet(() -> placeRepository.findByCityIgnoreCaseAndIsActiveTrueOrderByPopularityScoreDesc(city.trim())
                        .stream().findFirst()
                        .map(p -> new double[]{p.getLatitude().doubleValue(), p.getLongitude().doubleValue()})
                        .orElse(null));
    }

    /** A hotel without rooms has no price and can't be booked, so it is never suggested. */
    private boolean hasRooms(Hotel h) {
        return lowestPrice(h) != null;
    }

    private BigDecimal lowestPrice(Hotel h) {
        List<Room> rooms = roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(h.getId());
        return rooms.isEmpty() ? null : rooms.get(0).getPricePerNight();
    }

    static String hotelTier(Hotel h, BigDecimal price) {
        if ((h.getStarRating() != null && h.getStarRating() >= 5) || price.doubleValue() >= 180.0) return "Luxury";
        return price.doubleValue() >= 115.0 ? "Mid-Range" : "Budget";
    }

    /** Short lists are filled up from elsewhere; this marks those entries. */
    private static boolean isOtherCity(String wanted, String actual) {
        return wanted != null && !wanted.isBlank() && !wanted.trim().equalsIgnoreCase(actual);
    }

    private Map<String, Object> normalizeRequest(Map<String, Object> req, AuthUserPrincipal principal) {
        Map<String, Object> out = new LinkedHashMap<>(req);
        String startLocation = str(req.get("startLocation"), str(req.get("start_location"), "Colombo"));
        String endLocation = str(req.get("endLocation"), str(req.get("end_location"), ""));
        if (endLocation.isBlank()) {
            endLocation = startLocation;
        }
        out.put("startLocation", startLocation);
        out.put("endLocation", endLocation);
        out.put("budget", req.getOrDefault("budget", req.getOrDefault("budgetUSD", 350)));
        out.put("days", req.getOrDefault("days", req.getOrDefault("durationDays", 3)));
        out.put("partners", req.getOrDefault("partners", "Couple"));
        out.put("hasVehicle", Boolean.parseBoolean(String.valueOf(req.getOrDefault("hasVehicle", false))));

        String accomDesc = str(req.get("accommodationDescription"), str(req.get("accommodation_description"), str(req.get("description"), "")));
        out.put("accommodationDescription", accomDesc);

        boolean ignorePersonalization = Boolean.parseBoolean(String.valueOf(req.getOrDefault("ignorePersonalization", false)));
        if (!ignorePersonalization && principal != null && req.get("userPreferenceProfile") == null) {
            out.put("userPreferenceProfile", behaviorMonitorService.getProfileInsights(principal.getId()));
        }
        return out;
    }

    private Map<String, Object> buildDatabaseFallbackTrip(Map<String, Object> req) {
        int days = Math.max(1, Math.min(5, Integer.parseInt(String.valueOf(req.getOrDefault("days", 3)))));
        double budget = Double.parseDouble(String.valueOf(req.getOrDefault("budget", 350)));
        boolean hasVehicle = Boolean.parseBoolean(String.valueOf(req.getOrDefault("hasVehicle", false)));
        String startLocation = String.valueOf(req.getOrDefault("startLocation", "Colombo"));
        String endLocation = String.valueOf(req.getOrDefault("endLocation", startLocation));
        String accomDesc = str(req.get("accommodationDescription"), str(req.get("description"), "")).toLowerCase();
        List<String> vibes = extractVibes(req);

        @SuppressWarnings("unchecked")
        Map<String, Object> profile = req.get("userPreferenceProfile") instanceof Map<?, ?> m
                ? convertMap(m) : Map.of();
        double luxuryAffinity = profile.get("luxuryAffinityScore") != null
                ? Double.parseDouble(String.valueOf(profile.get("luxuryAffinityScore"))) : 0.5;

        List<TouristPlace> allPlaces = placeRepository.findByIsActiveTrueOrderByPopularityScoreDesc();
        Map<String, Double> cityScores = new LinkedHashMap<>();
        for (TouristPlace p : allPlaces) {
            if (!hasVehicle && Boolean.TRUE.equals(p.getRequiresOwnVehicle())) continue;
            double score = p.getPopularityScore().doubleValue();
            for (String v : vibes) {
                if (p.getVibeTags().stream().anyMatch(t -> t.equalsIgnoreCase(v))) {
                    score += 4.0;
                }
            }
            cityScores.merge(p.getCity(), score, Double::sum);
        }

        String requestedCity = str(req.get("destinationCity"), str(req.get("city"), ""));
        String chosenCity = !requestedCity.isBlank()
                ? requestedCity
                : cityScores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("Ella");

        List<TouristPlace> cityPlaces = allPlaces.stream()
                .filter(p -> p.getCity().equalsIgnoreCase(chosenCity))
                .filter(p -> hasVehicle || !Boolean.TRUE.equals(p.getRequiresOwnVehicle()))
                .toList();
        if (cityPlaces.isEmpty()) {
            cityPlaces = allPlaces.stream().limit(days * 2L).toList();
        }

        List<Hotel> cityHotels = hotelRepository
                .findByCityIgnoreCaseAndIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc(chosenCity, "approved")
                .stream().filter(this::hasRooms).toList();
        if (cityHotels.isEmpty()) {
            cityHotels = hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved")
                    .stream().filter(this::hasRooms).toList();
        }

        // Rank hotels by description match + luxury affinity within budget
        double nightlyBudget = Math.max(55.0, (budget * 0.65) / days);
        List<Hotel> scoredHotels = new ArrayList<>(cityHotels);
        scoredHotels.sort((a, b) -> Double.compare(scoreHotelFallback(b, accomDesc, luxuryAffinity, nightlyBudget),
                scoreHotelFallback(a, accomDesc, luxuryAffinity, nightlyBudget)));

        double[] originCoords = HUB_COORDS.getOrDefault(startLocation, new double[]{6.9271, 79.8612});
        double curLat = originCoords[0];
        double curLng = originCoords[1];
        String curName = startLocation;

        List<Map<String, Object>> dayList = new ArrayList<>();
        double totalCost = 0.0;
        double totalRouteKm = 0.0;
        int totalDriveMins = 0;
        int placeCursor = 0;

        for (int d = 1; d <= days; d++) {
            List<TouristPlace> slice = new ArrayList<>();
            for (int slot = 0; slot < 2 && placeCursor < cityPlaces.size(); slot++) {
                slice.add(cityPlaces.get(placeCursor++));
            }
            List<TouristPlace> orderedPlaces = orderPlacesWithDijkstra(slice, curLat, curLng);
            List<Map<String, Object>> items = new ArrayList<>();
            double dayKm = 0.0;
            int dayMins = 0;

            for (int sIdx = 0; sIdx < orderedPlaces.size(); sIdx++) {
                TouristPlace tp = orderedPlaces.get(sIdx);
                double legKm = estimateRoadKm(curLat, curLng, tp.getLatitude().doubleValue(), tp.getLongitude().doubleValue(), tp.getCity());
                int legMins = estimateDriveMins(legKm, tp.getCity());
                dayKm += legKm;
                dayMins += legMins;

                double fee = tp.getEntryFeeUsd().doubleValue();
                totalCost += fee;
                Map<String, Object> placeItem = new LinkedHashMap<>();
                placeItem.put("type", "place");
                placeItem.put("reference_id", tp.getId());
                placeItem.put("name", tp.getName());
                placeItem.put("title", tp.getName());
                placeItem.put("category", tp.getCategory());
                placeItem.put("latitude", tp.getLatitude());
                placeItem.put("longitude", tp.getLongitude());
                placeItem.put("timeSlot", sIdx == 0 ? "09:30 AM" : "02:30 PM");
                placeItem.put("durationMins", tp.getEstimatedDurationMins());
                placeItem.put("costUSD", fee);
                placeItem.put("notes", tp.getDescription());
                placeItem.put("image_url", tp.getImageUrl());
                placeItem.put("distanceFromPrevKm", round2(legKm));
                placeItem.put("estimatedDriveMinutes", legMins);
                placeItem.put("shortestPathNodes", List.of(curName, tp.getName()));
                items.add(placeItem);

                curLat = tp.getLatitude().doubleValue();
                curLng = tp.getLongitude().doubleValue();
                curName = tp.getName();
            }

            if (!scoredHotels.isEmpty()) {
                Hotel h = scoredHotels.get(0);
                List<HotelImage> imgs = hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(h.getId());
                List<String> amenities = amenityRepository.findNamesByHotelId(h.getId());
                double roomCost = lowestPrice(h).doubleValue();
                String imgUrl = imgs.isEmpty() ? "https://images.unsplash.com/photo-1566073771259-6a8506099945?w=800" : imgs.get(0).getImageUrl();
                double legKm = estimateRoadKm(curLat, curLng, h.getLatitude().doubleValue(), h.getLongitude().doubleValue(), h.getCity());
                int legMins = estimateDriveMins(legKm, h.getCity());
                dayKm += legKm;
                dayMins += legMins;
                totalCost += roomCost;

                String matchReason = !accomDesc.isBlank()
                        ? "Matched your accommodation description within budget"
                        : (luxuryAffinity >= 0.62 && ((h.getStarRating() != null && h.getStarRating() >= 5) || roomCost >= 180)
                        ? "Aligned with your preference for luxury stays within budget"
                        : "Top-rated stay near your Dijkstra route");

                Map<String, Object> hotelItem = new LinkedHashMap<>();
                hotelItem.put("type", "hotel");
                hotelItem.put("reference_id", h.getId());
                hotelItem.put("name", h.getName());
                hotelItem.put("title", h.getName());
                hotelItem.put("category", h.getPropertyType());
                hotelItem.put("starRating", h.getStarRating());
                hotelItem.put("tier", (h.getStarRating() != null && h.getStarRating() >= 5) || roomCost >= 180 ? "Luxury" : "Mid-Range");
                hotelItem.put("amenities", amenities);
                hotelItem.put("matchReason", matchReason);
                hotelItem.put("latitude", h.getLatitude());
                hotelItem.put("longitude", h.getLongitude());
                hotelItem.put("timeSlot", "06:30 PM Check-in");
                hotelItem.put("durationMins", 60);
                hotelItem.put("costUSD", roomCost);
                hotelItem.put("notes", HotelService.plainText(h.getDescription()));
                hotelItem.put("image_url", imgUrl);
                hotelItem.put("distanceFromPrevKm", round2(legKm));
                hotelItem.put("estimatedDriveMinutes", legMins);
                hotelItem.put("shortestPathNodes", List.of(curName, h.getName()));
                items.add(hotelItem);

                curLat = h.getLatitude().doubleValue();
                curLng = h.getLongitude().doubleValue();
                curName = h.getName();
            }

            totalRouteKm += round2(dayKm);
            totalDriveMins += dayMins;

            Map<String, Object> dayObj = new LinkedHashMap<>();
            dayObj.put("day", d);
            dayObj.put("title", "Day " + d + " in " + chosenCity);
            dayObj.put("dayRouteDistanceKm", round2(dayKm));
            dayObj.put("dayDriveMinutes", dayMins);
            dayObj.put("items", items);
            dayList.add(dayObj);
        }

        Map<String, Object> weatherSummary = Map.of(
                "condition", "Pleasant Tropical Breeze",
                "tempMaxC", 27.5,
                "rainProbability", 20,
                "advisory", "Generated with Aurelia Dijkstra & Preference planner"
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("engine", "spring-dijkstra-fallback");
        result.put("destination", chosenCity);
        result.put("startLocation", startLocation);
        result.put("endLocation", endLocation);
        result.put("accommodationDescription", req.get("accommodationDescription"));
        result.put("totalRouteDistanceKm", round2(totalRouteKm));
        result.put("totalDriveMinutes", totalDriveMins);
        result.put("surpriseReason", String.format(
                "We matched %s for your %d-day %s getaway (%s) — Dijkstra-optimized across %.1f km starting from %s.",
                chosenCity, days, String.join(" & ", vibes.isEmpty() ? List.of("Curated") : vibes),
                hasVehicle ? "own vehicle" : "easy public transit", totalRouteKm, startLocation
        ));
        result.put("weatherSummary", weatherSummary);
        result.put("totalEstimatedCost", round2(totalCost));
        result.put("targetBudget", budget);
        result.put("days", dayList);
        return result;
    }

    public Map<String, Object> recalculateWithJavaDijkstra(Map<String, Object> req) {
        String destination = str(req.get("destination"), "Ella");
        String startLocation = str(req.get("startLocation"), "Colombo");
        String endLocation = str(req.get("endLocation"), startLocation);
        double budget = req.get("budget") != null ? Double.parseDouble(String.valueOf(req.get("budget"))) : 350.0;

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> daysRaw = req.get("days") instanceof List<?> list
                ? list.stream().filter(Map.class::isInstance).map(m -> convertMap((Map<?, ?>) m)).toList()
                : List.of();

        double[] origin = HUB_COORDS.getOrDefault(startLocation, HUB_COORDS.getOrDefault(destination, new double[]{6.9271, 79.8612}));
        double curLat = origin[0];
        double curLng = origin[1];
        String curName = startLocation;

        double totalCost = 0.0;
        double totalKm = 0.0;
        int totalMins = 0;
        int globalOrder = 0;
        List<Map<String, Object>> outDays = new ArrayList<>();

        for (int dIdx = 0; dIdx < daysRaw.size(); dIdx++) {
            Map<String, Object> dayObj = daysRaw.get(dIdx);
            int dayNum = dayObj.get("day") != null
                    ? Integer.parseInt(String.valueOf(dayObj.get("day")))
                    : (dayObj.get("dayNumber") != null ? Integer.parseInt(String.valueOf(dayObj.get("dayNumber"))) : dIdx + 1);

            Object rawItemsObj = dayObj.get("items") != null ? dayObj.get("items") : dayObj.get("stops");
            List<Map<String, Object>> rawItems = rawItemsObj instanceof List<?> list
                    ? list.stream().filter(Map.class::isInstance).map(m -> convertMap((Map<?, ?>) m)).toList()
                    : List.of();

            List<Map<String, Object>> places = new ArrayList<>(rawItems.stream()
                    .filter(it -> !"hotel".equalsIgnoreCase(String.valueOf(it.getOrDefault("type", "place"))))
                    .toList());
            List<Map<String, Object>> hotels = rawItems.stream()
                    .filter(it -> "hotel".equalsIgnoreCase(String.valueOf(it.getOrDefault("type", "place"))))
                    .toList();

            // Greedy Dijkstra shortest-path ordering over visiting places
            List<Map<String, Object>> orderedPlaces = new ArrayList<>();
            while (!places.isEmpty()) {
                double fLat = curLat;
                double fLng = curLng;
                int bestIdx = 0;
                double bestDist = Double.MAX_VALUE;
                for (int i = 0; i < places.size(); i++) {
                    double pLat = coord(places.get(i).get("latitude"), places.get(i).get("lat"), fLat);
                    double pLng = coord(places.get(i).get("longitude"), places.get(i).get("lng"), fLng);
                    double dKm = estimateRoadKm(fLat, fLng, pLat, pLng, destination);
                    if (dKm < bestDist) {
                        bestDist = dKm;
                        bestIdx = i;
                    }
                }
                Map<String, Object> picked = new LinkedHashMap<>(places.remove(bestIdx));
                double pLat = coord(picked.get("latitude"), picked.get("lat"), curLat);
                double pLng = coord(picked.get("longitude"), picked.get("lng"), curLng);
                double legKm = estimateRoadKm(curLat, curLng, pLat, pLng, destination);
                int legMins = estimateDriveMins(legKm, destination);
                globalOrder++;
                picked.put("orderIndex", globalOrder);
                picked.put("distanceFromPrevKm", round2(legKm));
                picked.put("estimatedDriveMinutes", legMins);
                picked.put("shortestPathNodes", List.of(curName, String.valueOf(picked.getOrDefault("name", picked.getOrDefault("title", "Stop")))));

                double cost = coord(picked.get("costUSD"), picked.get("cost"), 0.0);
                totalCost += cost;
                totalKm += legKm;
                totalMins += legMins;

                curLat = pLat;
                curLng = pLng;
                curName = String.valueOf(picked.getOrDefault("name", picked.getOrDefault("title", "Stop")));
                orderedPlaces.add(picked);
            }

            List<Map<String, Object>> dayItems = new ArrayList<>(orderedPlaces);
            double dayKm = orderedPlaces.stream().mapToDouble(m -> coord(m.get("distanceFromPrevKm"), null, 0.0)).sum();
            int dayMins = orderedPlaces.stream().mapToInt(m -> (int) coord(m.get("estimatedDriveMinutes"), null, 0.0)).sum();

            for (Map<String, Object> h : hotels) {
                Map<String, Object> hCopy = new LinkedHashMap<>(h);
                double hLat = coord(hCopy.get("latitude"), hCopy.get("lat"), curLat);
                double hLng = coord(hCopy.get("longitude"), hCopy.get("lng"), curLng);
                double legKm = estimateRoadKm(curLat, curLng, hLat, hLng, destination);
                int legMins = estimateDriveMins(legKm, destination);
                globalOrder++;
                hCopy.put("orderIndex", globalOrder);
                hCopy.put("distanceFromPrevKm", round2(legKm));
                hCopy.put("estimatedDriveMinutes", legMins);
                hCopy.put("shortestPathNodes", List.of(curName, String.valueOf(hCopy.getOrDefault("name", hCopy.getOrDefault("title", "Stay")))));

                double cost = coord(hCopy.get("costUSD"), hCopy.get("pricePerNight"), coord(hCopy.get("cost"), null, 145.0));
                totalCost += cost;
                dayKm += legKm;
                dayMins += legMins;
                totalKm += legKm;
                totalMins += legMins;

                curLat = hLat;
                curLng = hLng;
                curName = String.valueOf(hCopy.getOrDefault("name", hCopy.getOrDefault("title", "Stay")));
                dayItems.add(hCopy);
            }

            Map<String, Object> outDay = new LinkedHashMap<>();
            outDay.put("day", dayNum);
            outDay.put("title", str(dayObj.get("title"), str(dayObj.get("theme"), "Day " + dayNum + " in " + destination)));
            outDay.put("dayRouteDistanceKm", round2(dayKm));
            outDay.put("dayDriveMinutes", dayMins);
            outDay.put("items", dayItems);
            outDays.add(outDay);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("success", true);
        res.put("engine", "spring-dijkstra-recalculator");
        res.put("destination", destination);
        res.put("startLocation", startLocation);
        res.put("endLocation", endLocation);
        res.put("targetBudget", budget);
        res.put("totalEstimatedCost", round2(totalCost));
        res.put("totalRouteDistanceKm", round2(totalKm));
        res.put("totalDriveMinutes", totalMins);
        res.put("days", outDays);
        return res;
    }

    private double scoreHotelFallback(Hotel h, String desc, double luxuryAffinity, double nightlyBudget) {
        double price = lowestPrice(h).doubleValue();
        List<String> amenities = amenityRepository.findNamesByHotelId(h.getId());

        String profile = (h.getName() + " " + h.getDescription() + " " + h.getPropertyType() + " " + String.join(" ", amenities)).toLowerCase();
        double score = h.getRating() != null ? h.getRating().doubleValue() : 4.5;

        if (!desc.isBlank()) {
            for (String token : desc.split("[,\\s]+")) {
                if (token.length() > 3 && profile.contains(token)) {
                    score += 1.6;
                }
            }
        }
        boolean isLuxury = (h.getStarRating() != null && h.getStarRating() >= 5) || price >= 180.0;
        if (luxuryAffinity >= 0.62 && isLuxury) {
            score += (price <= nightlyBudget * 1.25) ? 3.0 : 1.0;
        }
        if (price > nightlyBudget * 1.3) {
            score -= 1.8;
        }
        return score;
    }

    private List<TouristPlace> orderPlacesWithDijkstra(List<TouristPlace> stops, double startLat, double startLng) {
        List<TouristPlace> remaining = new ArrayList<>(stops);
        List<TouristPlace> ordered = new ArrayList<>();
        double curLat = startLat;
        double curLng = startLng;
        while (!remaining.isEmpty()) {
            double fLat = curLat;
            double fLng = curLng;
            int bestIdx = 0;
            double bestDist = Double.MAX_VALUE;
            for (int i = 0; i < remaining.size(); i++) {
                TouristPlace tp = remaining.get(i);
                double d = estimateRoadKm(fLat, fLng, tp.getLatitude().doubleValue(), tp.getLongitude().doubleValue(), tp.getCity());
                if (d < bestDist) {
                    bestDist = d;
                    bestIdx = i;
                }
            }
            TouristPlace chosen = remaining.remove(bestIdx);
            ordered.add(chosen);
            curLat = chosen.getLatitude().doubleValue();
            curLng = chosen.getLongitude().doubleValue();
        }
        return ordered;
    }

    public static double estimateRoadKm(double lat1, double lng1, double lat2, double lng2, String city) {
        double r = 6371.0;
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1);
        double dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        double straight = r * 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
        boolean hill = city != null && HILL_CITIES.stream().anyMatch(c -> city.toLowerCase().contains(c));
        return Math.round(straight * (hill ? 1.65 : 1.30) * 100.0) / 100.0;
    }

    public static int estimateDriveMins(double km, String city) {
        if (km <= 0.05) return 0;
        boolean hill = city != null && HILL_CITIES.stream().anyMatch(c -> city.toLowerCase().contains(c));
        double speed = hill ? 34.0 : 50.0;
        return Math.max(3, (int) Math.round((km / speed) * 60.0 + 4.0));
    }

    private Map<String, Object> buildDatabaseExtensionFallback(Map<String, Object> req) {
        int extraDays = Math.max(1, Math.min(3, Integer.parseInt(String.valueOf(req.getOrDefault("extraDays", req.getOrDefault("days", 1))))));
        int startDayNumber = Integer.parseInt(String.valueOf(req.getOrDefault("currentDayCount", 2))) + 1;
        String city = str(req.get("destination"), str(req.get("destinationCity"), "Ella"));
        Set<Long> usedIds = new HashSet<>();
        if (req.get("excludePlaceIds") instanceof List<?> ids) {
            ids.forEach(id -> usedIds.add(Long.parseLong(String.valueOf(id))));
        }

        List<TouristPlace> candidates = placeRepository.findByCityIgnoreCaseAndIsActiveTrueOrderByPopularityScoreDesc(city)
                .stream()
                .filter(p -> !usedIds.contains(p.getId()))
                .toList();
        if (candidates.isEmpty()) {
            candidates = placeRepository.findByIsActiveTrueOrderByPopularityScoreDesc().stream()
                    .filter(p -> !usedIds.contains(p.getId()))
                    .limit(extraDays * 2L)
                    .toList();
        }

        List<Map<String, Object>> newDays = new ArrayList<>();
        int cursor = 0;
        for (int i = 0; i < extraDays; i++) {
            int dayNum = startDayNumber + i;
            List<Map<String, Object>> items = new ArrayList<>();
            for (int k = 0; k < 2 && cursor < candidates.size(); k++) {
                TouristPlace tp = candidates.get(cursor++);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("type", "place");
                item.put("reference_id", tp.getId());
                item.put("name", tp.getName());
                item.put("title", tp.getName());
                item.put("category", tp.getCategory());
                item.put("latitude", tp.getLatitude());
                item.put("longitude", tp.getLongitude());
                item.put("timeSlot", k == 0 ? "10:00 AM" : "03:00 PM");
                item.put("durationMins", tp.getEstimatedDurationMins());
                item.put("costUSD", tp.getEntryFeeUsd());
                item.put("notes", tp.getDescription());
                item.put("image_url", tp.getImageUrl());
                items.add(item);
            }
            newDays.add(Map.of("day", dayNum, "title", "Extended Day " + dayNum + " in " + city, "items", items));
        }
        return Map.of("success", true, "engine", "spring-db-fallback", "addedDays", newDays);
    }

    private Map<String, Object> convertMap(Map<?, ?> src) {
        Map<String, Object> out = new LinkedHashMap<>();
        src.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }

    private double coord(Object a, Object b, double fallback) {
        Object val = a != null ? a : b;
        if (val == null) return fallback;
        try {
            return Double.parseDouble(String.valueOf(val));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private List<String> extractVibes(Map<String, Object> req) {
        if (req.get("vibes") instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        if (req.get("vibe") != null) {
            return List.of(String.valueOf(req.get("vibe")));
        }
        return List.of("Chill");
    }

    private String str(Object val, String fallback) {
        if (val == null) return fallback;
        String s = String.valueOf(val).trim();
        return s.isBlank() ? fallback : s;
    }
}
