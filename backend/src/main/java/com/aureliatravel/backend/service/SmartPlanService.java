package com.aureliatravel.backend.service;

import com.aureliatravel.backend.client.MlServiceClient;
import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.Room;
import com.aureliatravel.backend.entity.TouristPlace;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.RoomRepository;
import com.aureliatravel.backend.repository.TouristPlaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/**
 * Orchestrates Smart Plan surprise generation, trip extensions, and swap alternatives
 * via the Python FastAPI ML service with a PostgreSQL DB-backed heuristic fallback.
 */
@Service
public class SmartPlanService {

    private static final Logger log = LoggerFactory.getLogger(SmartPlanService.class);

    private final MlServiceClient mlServiceClient;
    private final HotelRepository hotelRepository;
    private final RoomRepository roomRepository;
    private final TouristPlaceRepository placeRepository;

    public SmartPlanService(
            MlServiceClient mlServiceClient,
            HotelRepository hotelRepository,
            RoomRepository roomRepository,
            TouristPlaceRepository placeRepository
    ) {
        this.mlServiceClient = mlServiceClient;
        this.hotelRepository = hotelRepository;
        this.roomRepository = roomRepository;
        this.placeRepository = placeRepository;
    }

    public Map<String, Object> generatePlan(Map<String, Object> req) {
        Map<String, Object> normalized = normalizeRequest(req);
        try {
            Map<String, Object> mlResp = mlServiceClient.planTrip(normalized);
            if (mlResp != null && !mlResp.isEmpty()) {
                mlResp.putIfAbsent("success", true);
                mlResp.putIfAbsent("engine", "ml-fastapi");
                return mlResp;
            }
        } catch (Exception ex) {
            log.warn("ML service unavailable during generatePlan, engaging DB heuristic fallback: {}", ex.getMessage());
        }
        return buildDatabaseFallbackTrip(normalized);
    }

    public Map<String, Object> extendPlan(Map<String, Object> req) {
        Map<String, Object> normalized = normalizeRequest(req);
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

    public Map<String, Object> getAlternatives(String city, String type, List<Long> excludeIds, BigDecimal maxPrice) {
        Set<Long> excluded = excludeIds != null ? new HashSet<>(excludeIds) : Set.of();

        if ("hotel".equalsIgnoreCase(type)) {
            List<Hotel> hotels = (city != null && !city.isBlank())
                    ? hotelRepository.findByCityIgnoreCaseAndIsActiveTrueOrderByRatingDesc(city)
                    : hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved");

            List<Map<String, Object>> results = hotels.stream()
                    .filter(h -> !excluded.contains(h.getId()))
                    .limit(4)
                    .map(h -> {
                        List<Room> rooms = roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(h.getId());
                        BigDecimal price = rooms.isEmpty() ? new BigDecimal("95.00") : rooms.get(0).getPricePerNight();
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("id", h.getId());
                        item.put("reference_id", h.getId());
                        item.put("type", "hotel");
                        item.put("name", h.getName());
                        item.put("title", h.getName());
                        item.put("city", h.getCity());
                        item.put("latitude", h.getLatitude());
                        item.put("longitude", h.getLongitude());
                        item.put("costUSD", price);
                        item.put("pricePerNight", price);
                        item.put("rating", h.getRating());
                        item.put("description", h.getDescription());
                        item.put("image_url", "https://images.unsplash.com/photo-1566073771259-6a8506099945?w=800");
                        return item;
                    })
                    .filter(m -> maxPrice == null || maxPrice.compareTo(BigDecimal.ZERO) <= 0
                            || ((BigDecimal) m.get("costUSD")).compareTo(maxPrice) <= 0)
                    .toList();
            return Map.of("success", true, "data", results);
        }

        List<TouristPlace> places = (city != null && !city.isBlank())
                ? placeRepository.findByCityIgnoreCaseAndIsActiveTrueOrderByPopularityScoreDesc(city)
                : placeRepository.findByIsActiveTrueOrderByPopularityScoreDesc();

        List<Map<String, Object>> results = places.stream()
                .filter(p -> !excluded.contains(p.getId()))
                .filter(p -> maxPrice == null || maxPrice.compareTo(BigDecimal.ZERO) <= 0
                        || p.getEntryFeeUsd().compareTo(maxPrice) <= 0)
                .limit(4)
                .map(p -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", p.getId());
                    item.put("reference_id", p.getId());
                    item.put("type", "place");
                    item.put("name", p.getName());
                    item.put("title", p.getName());
                    item.put("city", p.getCity());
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

    private Map<String, Object> normalizeRequest(Map<String, Object> req) {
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
        return out;
    }

    private Map<String, Object> buildDatabaseFallbackTrip(Map<String, Object> req) {
        int days = Math.max(1, Math.min(5, Integer.parseInt(String.valueOf(req.getOrDefault("days", 3)))));
        double budget = Double.parseDouble(String.valueOf(req.getOrDefault("budget", 350)));
        boolean hasVehicle = Boolean.parseBoolean(String.valueOf(req.getOrDefault("hasVehicle", false)));
        String startLocation = String.valueOf(req.getOrDefault("startLocation", "Colombo"));
        String endLocation = String.valueOf(req.getOrDefault("endLocation", startLocation));
        List<String> vibes = extractVibes(req);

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

        List<Hotel> cityHotels = hotelRepository.findByCityIgnoreCaseAndIsActiveTrueOrderByRatingDesc(chosenCity);
        if (cityHotels.isEmpty()) {
            cityHotels = hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved");
        }

        List<Map<String, Object>> dayList = new ArrayList<>();
        double totalCost = 0.0;
        int placeCursor = 0;

        for (int d = 1; d <= days; d++) {
            List<Map<String, Object>> items = new ArrayList<>();
            for (int slot = 0; slot < 2 && placeCursor < cityPlaces.size(); slot++) {
                TouristPlace tp = cityPlaces.get(placeCursor++);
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
                placeItem.put("timeSlot", slot == 0 ? "09:30 AM" : "02:30 PM");
                placeItem.put("durationMins", tp.getEstimatedDurationMins());
                placeItem.put("costUSD", fee);
                placeItem.put("notes", tp.getDescription());
                placeItem.put("image_url", tp.getImageUrl());
                items.add(placeItem);
            }
            if (!cityHotels.isEmpty()) {
                Hotel h = cityHotels.get((d - 1) % cityHotels.size());
                List<Room> rooms = roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(h.getId());
                double roomCost = rooms.isEmpty() ? 85.0 : rooms.get(0).getPricePerNight().doubleValue();
                totalCost += roomCost;
                Map<String, Object> hotelItem = new LinkedHashMap<>();
                hotelItem.put("type", "hotel");
                hotelItem.put("reference_id", h.getId());
                hotelItem.put("name", h.getName());
                hotelItem.put("title", h.getName());
                hotelItem.put("category", h.getPropertyType());
                hotelItem.put("latitude", h.getLatitude());
                hotelItem.put("longitude", h.getLongitude());
                hotelItem.put("timeSlot", "06:30 PM Check-in");
                hotelItem.put("durationMins", 60);
                hotelItem.put("costUSD", roomCost);
                hotelItem.put("notes", h.getDescription());
                hotelItem.put("image_url", "https://images.unsplash.com/photo-1566073771259-6a8506099945?w=800");
                items.add(hotelItem);
            }
            dayList.add(Map.of("day", d, "title", "Day " + d + " in " + chosenCity, "items", items));
        }

        Map<String, Object> weatherSummary = Map.of(
                "condition", "Pleasant Tropical Breeze",
                "tempMaxC", 27.5,
                "rainProbability", 20,
                "advisory", "Generated with Aurelia DB fallback planner"
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("engine", "spring-db-fallback");
        result.put("destination", chosenCity);
        result.put("startLocation", startLocation);
        result.put("endLocation", endLocation);
        result.put("surpriseReason", String.format(
                "We matched %s for your %d-day %s getaway (%s) starting from %s.",
                chosenCity, days, String.join(" & ", vibes.isEmpty() ? List.of("Curated") : vibes),
                hasVehicle ? "own vehicle" : "easy public transit", startLocation
        ));
        result.put("weatherSummary", weatherSummary);
        result.put("totalEstimatedCost", Math.round(totalCost * 100.0) / 100.0);
        result.put("targetBudget", budget);
        result.put("days", dayList);
        return result;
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
