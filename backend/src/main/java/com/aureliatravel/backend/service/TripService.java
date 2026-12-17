package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.MlFeedbackLog;
import com.aureliatravel.backend.entity.SavedTrip;
import com.aureliatravel.backend.entity.TripItem;
import com.aureliatravel.backend.repository.MlFeedbackLogRepository;
import com.aureliatravel.backend.repository.SavedTripRepository;
import com.aureliatravel.backend.repository.TripItemRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;

/**
 * Handles atomic persistence of Smart Plans, public UUID sharing, and ML reward feedback logging.
 */
@Service
public class TripService {

    private final SavedTripRepository savedTripRepository;
    private final TripItemRepository tripItemRepository;
    private final MlFeedbackLogRepository feedbackLogRepository;

    public TripService(
            SavedTripRepository savedTripRepository,
            TripItemRepository tripItemRepository,
            MlFeedbackLogRepository feedbackLogRepository
    ) {
        this.savedTripRepository = savedTripRepository;
        this.tripItemRepository = tripItemRepository;
        this.feedbackLogRepository = feedbackLogRepository;
    }

    @Transactional
    public Map<String, Object> saveTrip(Map<String, Object> req, AuthUserPrincipal principal) {
        Long existingId = req.get("id") != null ? Long.parseLong(String.valueOf(req.get("id"))) : null;
        SavedTrip trip = existingId != null
                ? savedTripRepository.findById(existingId).orElse(new SavedTrip())
                : new SavedTrip();

        if (trip.getId() != null && principal != null && trip.getUserId() != null
                && !Objects.equals(trip.getUserId(), principal.getId()) && !principal.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to update this trip");
        }

        if (principal != null) {
            trip.setUserId(principal.getId());
        }
        String destination = str(req.get("destination_city"), str(req.get("destination"), "Ella"));
        String startLocation = str(req.get("start_location"), str(req.get("startLocation"), "Colombo"));
        String endLocation = str(req.get("end_location"), str(req.get("endLocation"), startLocation));
        if (endLocation.isBlank()) endLocation = startLocation;

        trip.setDestinationCity(destination);
        trip.setStartLocation(startLocation);
        trip.setEndLocation(endLocation);
        trip.setTitle(str(req.get("title"), "Aurelia Surprise Trip to " + destination));
        trip.setDurationDays(intVal(req.getOrDefault("duration_days", req.getOrDefault("days", 2)), 2));
        BigDecimal budgetVal = decVal(req.get("target_budget_usd"), req.get("budget"), new BigDecimal("350"));
        trip.setBudget(budgetVal);
        trip.setTargetBudgetUsd(budgetVal);
        trip.setTotalEstimatedCostUsd(decVal(req.get("total_estimated_cost_usd"), req.get("totalEstimatedCost"), BigDecimal.ZERO));
        trip.setPartners(str(req.get("partners"), "Couple"));
        boolean hasVehicle = Boolean.parseBoolean(String.valueOf(req.getOrDefault("has_vehicle", req.getOrDefault("hasVehicle", false))));
        trip.setHasVehicle(hasVehicle);
        trip.setTransportMode(str(req.get("transport_mode"), hasVehicle ? "Own Vehicle" : "Public / Tuk-Tuk"));
        trip.setSurpriseReason(str(req.get("surprise_reason"), str(req.get("surpriseReason"), "")));
        if (req.get("vibes") instanceof List<?> vibesList) {
            List<String> vs = vibesList.stream().map(String::valueOf).toList();
            trip.setVibes(vs);
            trip.setVibe(String.join(", ", vs));
        }
        if (req.get("weatherSummary") instanceof Map<?, ?> ws) {
            Map<String, Object> converted = new LinkedHashMap<>();
            ws.forEach((k, v) -> converted.put(String.valueOf(k), v));
            trip.setWeatherSummary(converted);
        }
        if (trip.getShareUuid() == null) {
            trip.setShareUuid(UUID.randomUUID());
        }
        trip.setIsPublic(true);
        trip = savedTripRepository.save(trip);

        // Replace trip_items atomically
        tripItemRepository.deleteByTripId(trip.getId());
        List<TripItem> newItems = new ArrayList<>();
        if (req.get("days") instanceof List<?> daysList) {
            for (int dIdx = 0; dIdx < daysList.size(); dIdx++) {
                if (!(daysList.get(dIdx) instanceof Map<?, ?> dayMap)) continue;
                int dayNum = dayMap.get("day") != null ? Integer.parseInt(String.valueOf(dayMap.get("day"))) : (dIdx + 1);
                if (dayMap.get("items") instanceof List<?> itemsList) {
                    for (int sIdx = 0; sIdx < itemsList.size(); sIdx++) {
                        if (!(itemsList.get(sIdx) instanceof Map<?, ?> itemMap)) continue;
                        TripItem item = new TripItem();
                        item.setTripId(trip.getId());
                        String type = str(itemMap.get("type"), str(itemMap.get("item_type"), "place")).toUpperCase();
                        item.setItemType("HOTEL".equals(type) ? "HOTEL" : "PLACE");
                        Object ref = itemMap.get("reference_id") != null ? itemMap.get("reference_id") : itemMap.get("id");
                        if (ref != null && String.valueOf(ref).matches("\\d+")) {
                            item.setReferenceId(Long.parseLong(String.valueOf(ref)));
                        }
                        item.setTitle(str(itemMap.get("title"), str(itemMap.get("name"), "Stop")));
                        item.setCategory(str(itemMap.get("category"), "Attraction"));
                        item.setLatitude(decVal(itemMap.get("latitude"), itemMap.get("lat"), new BigDecimal("7.8731")));
                        item.setLongitude(decVal(itemMap.get("longitude"), itemMap.get("lng"), new BigDecimal("80.7718")));
                        item.setDayNumber(dayNum);
                        item.setStopOrder(sIdx + 1);
                        item.setTimeSlot(str(itemMap.get("timeSlot"), str(itemMap.get("time_slot"), "Morning")));
                        item.setDurationMins(intVal(itemMap.get("durationMins"), 90));
                        item.setEstimatedCostUsd(decVal(itemMap.get("costUSD"), itemMap.get("estimated_cost_usd"), BigDecimal.ZERO));
                        item.setCustomNotes(str(itemMap.get("notes"), str(itemMap.get("custom_notes"), "")));
                        item.setImageUrl(str(itemMap.get("image_url"), str(itemMap.get("image"), "")));
                        newItems.add(item);
                    }
                }
            }
        }
        tripItemRepository.saveAll(newItems);

        return Map.of(
                "success", true,
                "message", "Trip saved successfully",
                "tripId", trip.getId(),
                "shareUuid", trip.getShareUuid().toString(),
                "data", hydrateTrip(trip, newItems)
        );
    }

    public Map<String, Object> getMyTrips(AuthUserPrincipal principal) {
        List<SavedTrip> trips = savedTripRepository.findByUserIdOrderByCreatedAtDesc(principal.getId());
        List<Map<String, Object>> hydrated = trips.stream()
                .map(t -> hydrateTrip(t, tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(t.getId())))
                .toList();
        return Map.of("success", true, "data", hydrated);
    }

    @Transactional
    public Map<String, Object> deleteTrip(Long id, AuthUserPrincipal principal) {
        SavedTrip trip = savedTripRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        if (principal != null && trip.getUserId() != null
                && !Objects.equals(trip.getUserId(), principal.getId()) && !principal.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to delete this trip");
        }
        savedTripRepository.delete(trip);
        return Map.of("success", true, "message", "Trip deleted");
    }

    public Map<String, Object> getSharedTrip(String uuidStr) {
        UUID uuid;
        try {
            uuid = UUID.fromString(uuidStr);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid share UUID");
        }
        SavedTrip trip = savedTripRepository.findByShareUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shared trip not found"));
        List<TripItem> items = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(trip.getId());
        return Map.of("success", true, "data", hydrateTrip(trip, items));
    }

    @Transactional
    public Map<String, Object> recordFeedback(Map<String, Object> req, AuthUserPrincipal principal) {
        MlFeedbackLog logEntry = new MlFeedbackLog();
        if (req.get("tripId") != null && String.valueOf(req.get("tripId")).matches("\\d+")) {
            logEntry.setTripId(Long.parseLong(String.valueOf(req.get("tripId"))));
        }
        if (principal != null) {
            logEntry.setUserId(principal.getId());
        }
        logEntry.setDestinationCity(str(req.get("destinationCity"), ""));
        logEntry.setItemType(str(req.get("itemType"), "TRIP").toUpperCase());
        if (req.get("referenceId") != null && String.valueOf(req.get("referenceId")).matches("\\d+")) {
            logEntry.setReferenceId(Long.parseLong(String.valueOf(req.get("referenceId"))));
        }
        String action = str(req.get("actionType"), "CONFIRMED").toUpperCase();
        logEntry.setActionType(action);
        BigDecimal defaultReward = switch (action) {
            case "CONFIRMED", "SWAPPED_IN" -> new BigDecimal("1.00");
            case "SWAPPED_OUT", "DELETED" -> new BigDecimal("-1.00");
            default -> BigDecimal.ZERO;
        };
        logEntry.setRewardSignal(decVal(req.get("rewardSignal"), null, defaultReward));
        if (req.get("contextSnapshot") instanceof Map<?, ?> ctx) {
            Map<String, Object> snapshot = new LinkedHashMap<>();
            ctx.forEach((k, v) -> snapshot.put(String.valueOf(k), v));
            logEntry.setContextSnapshot(snapshot);
        }
        feedbackLogRepository.save(logEntry);
        return Map.of("success", true, "message", "Feedback logged");
    }

    private Map<String, Object> hydrateTrip(SavedTrip t, List<TripItem> items) {
        Map<Integer, List<Map<String, Object>>> byDay = new TreeMap<>();
        String coverImage = "https://images.unsplash.com/photo-1586613835341-78c143aef52c?w=800";
        for (TripItem item : items) {
            if (item.getImageUrl() != null && !item.getImageUrl().isBlank()) {
                coverImage = item.getImageUrl();
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", item.getId());
            m.put("reference_id", item.getReferenceId());
            m.put("type", item.getItemType().toLowerCase());
            m.put("title", item.getTitle());
            m.put("name", item.getTitle());
            m.put("category", item.getCategory());
            m.put("latitude", item.getLatitude());
            m.put("longitude", item.getLongitude());
            m.put("lat", item.getLatitude());
            m.put("lng", item.getLongitude());
            m.put("timeSlot", item.getTimeSlot());
            m.put("durationMins", item.getDurationMins());
            m.put("costUSD", item.getEstimatedCostUsd());
            m.put("notes", item.getCustomNotes());
            m.put("image_url", item.getImageUrl());
            byDay.computeIfAbsent(item.getDayNumber(), k -> new ArrayList<>()).add(m);
        }
        List<Map<String, Object>> days = byDay.entrySet().stream()
                .map(e -> Map.<String, Object>of("day", e.getKey(), "items", e.getValue()))
                .toList();

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", t.getId());
        map.put("title", t.getTitle());
        map.put("destination", t.getDestinationCity());
        map.put("destination_city", t.getDestinationCity());
        map.put("startLocation", t.getStartLocation());
        map.put("endLocation", t.getEndLocation());
        map.put("daysCount", t.getDurationDays());
        map.put("duration_days", t.getDurationDays());
        map.put("budget", t.getTargetBudgetUsd());
        map.put("totalEstimatedCost", t.getTotalEstimatedCostUsd());
        map.put("partners", t.getPartners());
        map.put("hasVehicle", t.getHasVehicle());
        map.put("vibes", t.getVibes());
        map.put("surpriseReason", t.getSurpriseReason());
        map.put("weatherSummary", t.getWeatherSummary());
        map.put("shareUuid", t.getShareUuid() != null ? t.getShareUuid().toString() : null);
        map.put("cover_image", coverImage);
        map.put("itemCount", items.size());
        map.put("days", days);
        map.put("created_at", t.getCreatedAt());
        return map;
    }

    private String str(Object obj, String fallback) {
        if (obj == null) return fallback;
        String s = String.valueOf(obj).trim();
        return s.isBlank() ? fallback : s;
    }

    private int intVal(Object obj, int fallback) {
        if (obj == null) return fallback;
        return Integer.parseInt(String.valueOf(obj));
    }

    private BigDecimal decVal(Object a, Object b, BigDecimal fallback) {
        Object val = a != null ? a : b;
        if (val == null || String.valueOf(val).isBlank()) return fallback;
        return new BigDecimal(String.valueOf(val));
    }
}
