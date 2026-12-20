package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.MlFeedbackLog;
import com.aureliatravel.backend.entity.SavedTrip;
import com.aureliatravel.backend.entity.TripItem;
import com.aureliatravel.backend.repository.MlFeedbackLogRepository;
import com.aureliatravel.backend.repository.SavedTripRepository;
import com.aureliatravel.backend.repository.TripItemRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/**
 * Handles atomic persistence of Smart Plans, full trip lifecycle (SAVED / ACTIVE / COMPLETED),
 * Dijkstra auto-recalculation on customize, live GPS proximity tracking, and behavioral ML learning.
 */
@Service
public class TripService {

    /** NS-28: image URL allow-list; defaults apply when not injected (unit tests). */
    private ImageUrlPolicy imageUrlPolicy = ImageUrlPolicy.defaults();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setImageUrlPolicy(ImageUrlPolicy imageUrlPolicy) {
        this.imageUrlPolicy = imageUrlPolicy;
    }

    private static final double GPS_PROXIMITY_RADIUS_KM = 2.5;

    private final SavedTripRepository savedTripRepository;
    private final TripItemRepository tripItemRepository;
    private final MlFeedbackLogRepository feedbackLogRepository;
    private final SmartPlanService smartPlanService;
    private final UserBehaviorMonitorService behaviorMonitorService;

    public TripService(
            SavedTripRepository savedTripRepository,
            TripItemRepository tripItemRepository,
            MlFeedbackLogRepository feedbackLogRepository,
            SmartPlanService smartPlanService,
            UserBehaviorMonitorService behaviorMonitorService
    ) {
        this.savedTripRepository = savedTripRepository;
        this.tripItemRepository = tripItemRepository;
        this.feedbackLogRepository = feedbackLogRepository;
        this.smartPlanService = smartPlanService;
        this.behaviorMonitorService = behaviorMonitorService;
    }

    @Transactional
    public Map<String, Object> saveTrip(Map<String, Object> req, AuthUserPrincipal principal) {
        Long existingId = (req.get("id") != null && String.valueOf(req.get("id")).matches("\\d+"))
                ? Long.parseLong(String.valueOf(req.get("id")))
                : null;
        SavedTrip trip = existingId != null
                ? savedTripRepository.findById(existingId).orElse(new SavedTrip())
                : new SavedTrip();

        if (trip.getId() != null) {
            verifyOwnership(trip, principal, "update");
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
        if (req.get("status") != null) {
            trip.setStatus(normalizeStatus(String.valueOf(req.get("status"))));
        } else if (trip.getStatus() == null || trip.getStatus().isBlank()) {
            trip.setStatus("SAVED");
        }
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
        String accomDesc = str(req.get("accommodationDescription"), str(req.get("accommodation_description"), ""));
        if (!accomDesc.isBlank()) {
            trip.setAccommodationDescription(accomDesc);
        }

        if (req.get("vibes") instanceof List<?> vibesList) {
            List<String> vs = vibesList.stream().map(String::valueOf).toList();
            trip.setVibes(vs);
            trip.setVibe(String.join(", ", vs));
        }
        if (req.get("weatherSummary") instanceof Map<?, ?> ws) {
            trip.setWeatherSummary(convertMap(ws));
        }

        // Persist full structured itinerary snapshot (route distances, drive mins, shortest paths, hotel matchReason)
        Map<String, Object> itinerarySnapshot = new LinkedHashMap<>();
        if (req.get("days") instanceof List<?> daysList) {
            itinerarySnapshot.put("days", daysList);
        }
        if (req.get("totalRouteDistanceKm") != null) {
            itinerarySnapshot.put("totalRouteDistanceKm", req.get("totalRouteDistanceKm"));
        }
        if (req.get("totalDriveMinutes") != null) {
            itinerarySnapshot.put("totalDriveMinutes", req.get("totalDriveMinutes"));
        }
        if (!itinerarySnapshot.isEmpty()) {
            trip.setItineraryJson(itinerarySnapshot);
        }

        if (trip.getShareUuid() == null) {
            trip.setShareUuid(UUID.randomUUID());
        }
        // Trips are private until the owner shares them (POST /{id}/share). Saving never changes
        // that choice, whatever the request says.
        trip = savedTripRepository.save(trip);

        List<TripItem> newItems = replaceTripItems(trip.getId(), req.get("days"));

        Map<String, Object> hydrated = hydrateTrip(trip, newItems);
        return Map.of(
                "success", true,
                "message", "Trip saved successfully",
                "tripId", trip.getId(),
                "shareUuid", trip.getShareUuid().toString(),
                "data", hydrated
        );
    }

    public Map<String, Object> getMyTrips(AuthUserPrincipal principal) {
        return getTripsByStatus(principal, null);
    }

    public Map<String, Object> getTripsByStatus(AuthUserPrincipal principal, String statusFilter) {
        List<SavedTrip> allTrips = savedTripRepository.findByUserIdOrderByUpdatedAtDesc(principal.getId());
        List<Map<String, Object>> hydratedAll = allTrips.stream()
                .map(t -> hydrateTrip(t, tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(t.getId())))
                .toList();

        Map<String, Object> activeTrip = hydratedAll.stream()
                .filter(t -> "ACTIVE".equalsIgnoreCase(String.valueOf(t.get("status"))))
                .findFirst()
                .orElse(null);

        List<Map<String, Object>> savedTrips = hydratedAll.stream()
                .filter(t -> "SAVED".equalsIgnoreCase(String.valueOf(t.get("status"))))
                .toList();

        List<Map<String, Object>> pastTrips = hydratedAll.stream()
                .filter(t -> "COMPLETED".equalsIgnoreCase(String.valueOf(t.get("status")))
                        || "PAST".equalsIgnoreCase(String.valueOf(t.get("status"))))
                .toList();

        List<Map<String, Object>> filtered = hydratedAll;
        if (statusFilter != null && !statusFilter.isBlank()) {
            String normalized = normalizeStatus(statusFilter);
            filtered = hydratedAll.stream()
                    .filter(t -> normalized.equalsIgnoreCase(String.valueOf(t.get("status"))))
                    .toList();
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("success", true);
        res.put("data", filtered);
        res.put("activeTrip", activeTrip);
        res.put("savedTrips", savedTrips);
        res.put("pastTrips", pastTrips);
        return res;
    }

    @Transactional
    public Map<String, Object> renameTrip(Long id, String newTitle, AuthUserPrincipal principal) {
        SavedTrip trip = findOwnedTrip(id, principal, "rename");
        String cleaned = newTitle != null ? newTitle.trim() : "";
        if (cleaned.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trip title cannot be blank");
        }
        trip.setTitle(cleaned.length() > 180 ? cleaned.substring(0, 180) : cleaned);
        trip = savedTripRepository.save(trip);
        List<TripItem> items = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(trip.getId());
        return Map.of("success", true, "message", "Trip renamed", "data", hydrateTrip(trip, items));
    }

    @Transactional
    public Map<String, Object> startTrip(Long id, AuthUserPrincipal principal) {
        SavedTrip target = findOwnedTrip(id, principal, "start");

        // Pause any previously active trip for this user back to SAVED
        if (principal != null) {
            List<SavedTrip> activeList = savedTripRepository.findByUserIdAndStatusIgnoreCaseOrderByUpdatedAtDesc(principal.getId(), "ACTIVE");
            for (SavedTrip prev : activeList) {
                if (!Objects.equals(prev.getId(), target.getId())) {
                    prev.setStatus("SAVED");
                    savedTripRepository.save(prev);
                }
            }
        }

        target.setStatus("ACTIVE");
        target.setStartedAt(Instant.now());
        target.setCompletedAt(null);
        target.setCurrentStopIndex(0);
        target = savedTripRepository.save(target);

        if (principal != null) {
            behaviorMonitorService.recordLifecycleEvent(principal.getId(), target.getId(), "TRIP_START",
                    Map.of("destination", target.getDestinationCity()));
        }

        List<TripItem> items = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(target.getId());
        return Map.of("success", true, "message", "Live trip started!", "data", hydrateTrip(target, items));
    }

    @Transactional
    public Map<String, Object> completeTrip(Long id, AuthUserPrincipal principal) {
        SavedTrip target = findOwnedTrip(id, principal, "complete");
        target.setStatus("COMPLETED");
        target.setCompletedAt(Instant.now());
        target = savedTripRepository.save(target);
        List<TripItem> items = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(target.getId());
        return Map.of("success", true, "message", "Trip marked as completed!", "data", hydrateTrip(target, items));
    }

    @Transactional
    public Map<String, Object> reuseTrip(Long id, Map<String, Object> req, AuthUserPrincipal principal) {
        SavedTrip source = savedTripRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        if (!Boolean.TRUE.equals(source.getIsPublic())) {
            verifyOwnership(source, principal, "reuse");
        }

        List<TripItem> sourceItems = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(source.getId());
        Map<String, Object> hydratedSource = hydrateTrip(source, sourceItems);

        Map<String, Object> recalcReq = new LinkedHashMap<>();
        recalcReq.put("destination", source.getDestinationCity());
        recalcReq.put("startLocation", source.getStartLocation());
        recalcReq.put("endLocation", source.getEndLocation());
        recalcReq.put("budget", source.getTargetBudgetUsd());
        recalcReq.put("hasVehicle", source.getHasVehicle());
        recalcReq.put("days", hydratedSource.get("days"));
        if (req != null && req.get("travelDates") != null) {
            recalcReq.put("travelDates", req.get("travelDates"));
        }

        Map<String, Object> refreshed = smartPlanService.recalculateItinerary(recalcReq);

        SavedTrip cloned = new SavedTrip();
        cloned.setUserId(principal != null ? principal.getId() : source.getUserId());
        String baseTitle = source.getTitle() != null ? source.getTitle() : ("Trip to " + source.getDestinationCity());
        cloned.setTitle(req != null && req.get("title") != null ? String.valueOf(req.get("title")) : (baseTitle + " (Reused)"));
        cloned.setStatus("SAVED");
        cloned.setDestinationCity(source.getDestinationCity());
        cloned.setStartLocation(source.getStartLocation());
        cloned.setEndLocation(source.getEndLocation());
        cloned.setDurationDays(source.getDurationDays());
        cloned.setBudget(source.getBudget());
        cloned.setTargetBudgetUsd(source.getTargetBudgetUsd());
        cloned.setTotalEstimatedCostUsd(decVal(refreshed.get("totalEstimatedCost"), null, source.getTotalEstimatedCostUsd()));
        cloned.setPartners(source.getPartners());
        cloned.setHasVehicle(source.getHasVehicle());
        cloned.setTransportMode(source.getTransportMode());
        cloned.setVibes(source.getVibes() != null ? new ArrayList<>(source.getVibes()) : new ArrayList<>());
        cloned.setVibe(source.getVibe());
        cloned.setSurpriseReason(source.getSurpriseReason());
        cloned.setAccommodationDescription(source.getAccommodationDescription());
        cloned.setWeatherSummary(refreshed.get("weatherSummary") instanceof Map<?, ?> wm ? convertMap(wm) : source.getWeatherSummary());
        cloned.setItineraryJson(refreshed);
        cloned.setReusedFromTripId(source.getId());
        cloned.setShareUuid(UUID.randomUUID());
        cloned.setIsPublic(false);

        cloned = savedTripRepository.save(cloned);
        List<TripItem> newItems = replaceTripItems(cloned.getId(), refreshed.get("days"));

        if (principal != null) {
            behaviorMonitorService.recordLifecycleEvent(principal.getId(), cloned.getId(), "TRIP_REUSE",
                    Map.of("reusedFromTripId", source.getId(), "destination", cloned.getDestinationCity()));
        }

        return Map.of(
                "success", true,
                "message", "Trip cloned & refreshed with Dijkstra route",
                "data", hydrateTrip(cloned, newItems)
        );
    }

    @Transactional
    public Map<String, Object> updateLiveLocation(Long id, Map<String, Object> req, AuthUserPrincipal principal) {
        SavedTrip trip = findOwnedTrip(id, principal, "update location");
        double userLat = coordVal(req.get("latitude"), req.get("lat"));
        double userLng = coordVal(req.get("longitude"), req.get("lng"));

        List<TripItem> items = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(trip.getId());
        List<Map<String, Object>> flatStops = flattenStopsForTracking(trip, items);

        int prevIdx = trip.getCurrentStopIndex() != null ? trip.getCurrentStopIndex() : 0;
        int chosenIdx = prevIdx;
        double closestDist = Double.MAX_VALUE;
        int closestIdx = 0;

        for (int i = 0; i < flatStops.size(); i++) {
            Map<String, Object> stop = flatStops.get(i);
            double sLat = Double.parseDouble(String.valueOf(stop.get("latitude")));
            double sLng = Double.parseDouble(String.valueOf(stop.get("longitude")));
            double d = haversineKm(userLat, userLng, sLat, sLng);
            if (d < closestDist) {
                closestDist = d;
                closestIdx = i;
            }
        }

        if (!flatStops.isEmpty()) {
            // Auto-select stop when inside proximity radius (<= 2.5km), preferring nearest match
            if (closestDist <= GPS_PROXIMITY_RADIUS_KM) {
                chosenIdx = closestIdx;
            } else {
                // Keep valid bounds while pointing to nearest forward or closest stop
                chosenIdx = Math.max(0, Math.min(flatStops.size() - 1, Math.max(prevIdx, closestIdx)));
            }
        } else {
            chosenIdx = 0;
            closestDist = 0.0;
        }

        trip.setLastKnownLat(userLat);
        trip.setLastKnownLng(userLng);
        trip.setLastLocationUpdatedAt(Instant.now());
        trip.setCurrentStopIndex(chosenIdx);
        savedTripRepository.save(trip);

        Map<String, Object> activeStop = (!flatStops.isEmpty() && chosenIdx < flatStops.size()) ? flatStops.get(chosenIdx) : null;
        Map<String, Object> nextStop = (!flatStops.isEmpty() && chosenIdx + 1 < flatStops.size()) ? flatStops.get(chosenIdx + 1) : null;

        double distToNext = 0.0;
        if (nextStop != null) {
            distToNext = haversineKm(
                    userLat, userLng,
                    Double.parseDouble(String.valueOf(nextStop.get("latitude"))),
                    Double.parseDouble(String.valueOf(nextStop.get("longitude")))
            );
        }

        int totalStops = flatStops.size();
        int progressPercent = totalStops > 0 ? (int) Math.round(((chosenIdx + 1) * 100.0) / totalStops) : 0;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("success", true);
        res.put("currentStopIndex", chosenIdx);
        res.put("activeStop", activeStop);
        res.put("nextStop", nextStop);
        res.put("distanceToActiveKm", round2(closestDist));
        res.put("distanceToNextKm", round2(distToNext));
        res.put("withinStopRadius", closestDist <= GPS_PROXIMITY_RADIUS_KM);
        res.put("progressPercent", progressPercent);
        res.put("totalStops", totalStops);
        res.put("data", hydrateTrip(trip, items));
        return res;
    }

    @Transactional
    public Map<String, Object> customizeTrip(Long id, Map<String, Object> req, AuthUserPrincipal principal) {
        SavedTrip trip = findOwnedTrip(id, principal, "customize");
        List<TripItem> existingItems = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(trip.getId());
        Map<String, Object> prevHydrated = hydrateTrip(trip, existingItems);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> prevDays = prevHydrated.get("days") instanceof List<?> list
                ? list.stream().filter(Map.class::isInstance).map(m -> convertMap((Map<?, ?>) m)).toList()
                : List.of();

        Object rawNewDays = req.get("days");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> newDays = rawNewDays instanceof List<?> list
                ? list.stream().filter(Map.class::isInstance).map(m -> convertMap((Map<?, ?>) m)).toList()
                : prevDays;

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> explicitEvents = req.get("events") instanceof List<?> list
                ? list.stream().filter(Map.class::isInstance).map(m -> convertMap((Map<?, ?>) m)).toList()
                : null;

        // 1. Run behavioral customer learning monitor
        Map<String, Object> learnedInsights = behaviorMonitorService.observeTripCustomization(
                principal != null ? principal.getId() : trip.getUserId(),
                trip.getId(),
                trip.getDestinationCity(),
                prevDays,
                newDays,
                explicitEvents
        );

        // 2. Recalculate Dijkstra shortest path, distances, drive times & total budget via FastAPI (with Java fallback)
        Map<String, Object> recalcPayload = new LinkedHashMap<>();
        recalcPayload.put("destination", str(req.get("destination"), trip.getDestinationCity()));
        recalcPayload.put("startLocation", str(req.get("startLocation"), trip.getStartLocation()));
        recalcPayload.put("endLocation", str(req.get("endLocation"), trip.getEndLocation()));
        recalcPayload.put("budget", req.getOrDefault("budget", trip.getTargetBudgetUsd()));
        recalcPayload.put("hasVehicle", req.getOrDefault("hasVehicle", trip.getHasVehicle()));
        recalcPayload.put("days", newDays);
        if (req.get("visitingPlaces") != null) recalcPayload.put("visitingPlaces", req.get("visitingPlaces"));
        if (req.get("accommodations") != null) recalcPayload.put("accommodations", req.get("accommodations"));

        Map<String, Object> recalculated = smartPlanService.recalculateItinerary(recalcPayload);

        // 3. Persist updated trip metadata, itineraryJson & trip_items
        if (req.get("title") != null && !String.valueOf(req.get("title")).isBlank()) {
            trip.setTitle(String.valueOf(req.get("title")).trim());
        }
        if (req.get("budget") != null) {
            BigDecimal b = decVal(req.get("budget"), null, trip.getTargetBudgetUsd());
            trip.setBudget(b);
            trip.setTargetBudgetUsd(b);
        }
        Map<String, Object> hydrated = storeItinerary(trip, recalculated);

        return Map.of(
                "success", true,
                "message", "Trip customized & Dijkstra route recalculated",
                "data", hydrated,
                "learnedInsights", learnedInsights
        );
    }

    /** The trip's days as saved, each with its stops under "items". */
    public List<Map<String, Object>> currentDays(SavedTrip trip) {
        Object days = hydrateTrip(trip, tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(trip.getId())).get("days");
        List<Map<String, Object>> out = new ArrayList<>();
        if (days instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> raw)) continue;
                Map<String, Object> day = convertMap(raw);
                if (day.get("items") == null && day.get("stops") != null) day.put("items", day.remove("stops"));
                if (day.get("day") == null && day.get("dayNumber") != null) day.put("day", day.get("dayNumber"));
                out.add(day);
            }
        }
        return out;
    }

    /** Saves an itinerary the owner approved, and learns from it like any other customization. */
    @Transactional
    public Map<String, Object> saveItinerary(SavedTrip trip, Map<String, Object> itinerary, Long userId) {
        List<Map<String, Object>> newDays = new ArrayList<>();
        if (itinerary.get("days") instanceof List<?> list) {
            list.forEach(d -> { if (d instanceof Map<?, ?> m) newDays.add(convertMap(m)); });
        }
        behaviorMonitorService.observeTripCustomization(
                userId, trip.getId(), trip.getDestinationCity(), currentDays(trip), newDays, null);
        return storeItinerary(trip, itinerary);
    }

    private Map<String, Object> storeItinerary(SavedTrip trip, Map<String, Object> itinerary) {
        trip.setTotalEstimatedCostUsd(decVal(itinerary.get("totalEstimatedCost"), null, trip.getTotalEstimatedCostUsd()));
        if (itinerary.get("days") instanceof List<?> days) {
            trip.setDurationDays(Math.max(1, days.size()));
        }
        if (itinerary.get("weatherSummary") instanceof Map<?, ?> weather) {
            trip.setWeatherSummary(convertMap(weather));
        }
        trip.setItineraryJson(itinerary);
        SavedTrip saved = savedTripRepository.save(trip);
        return hydrateTrip(saved, replaceTripItems(saved.getId(), itinerary.get("days")));
    }

    @Transactional
    public Map<String, Object> deleteTrip(Long id, AuthUserPrincipal principal) {
        SavedTrip trip = findOwnedTrip(id, principal, "delete");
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
                .filter(t -> Boolean.TRUE.equals(t.getIsPublic()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shared trip not found"));
        List<TripItem> items = tripItemRepository.findByTripIdOrderByDayNumberAscStopOrderAsc(trip.getId());
        return Map.of("success", true, "data", toPublicView(hydrateTrip(trip, items)));
    }

    /**
     * Fields that must never appear on a public share link (NS-12): the traveller's live GPS
     * position and when it was taken, and progress details that reveal where they are now.
     */
    static final List<String> PRIVATE_TRIP_FIELDS = List.of(
            "lastKnownLat", "lastKnownLng", "lastLocationUpdatedAt",
            "startedAt", "completedAt", "currentStopIndex", "status", "reusedFromTripId"
    );

    static Map<String, Object> toPublicView(Map<String, Object> hydrated) {
        Map<String, Object> view = new LinkedHashMap<>(hydrated);
        PRIVATE_TRIP_FIELDS.forEach(view::remove);
        return view;
    }

    /** Makes the trip viewable through its share link and returns the link id. */
    @Transactional
    public Map<String, Object> shareTrip(Long id, AuthUserPrincipal principal) {
        SavedTrip trip = findOwnedTrip(id, principal, "share");
        if (trip.getShareUuid() == null) {
            trip.setShareUuid(UUID.randomUUID());
        }
        trip.setIsPublic(true);
        savedTripRepository.save(trip);
        return Map.of("success", true, "shareUuid", trip.getShareUuid().toString());
    }

    /** Stops sharing; the old link stops working for good because the id is replaced. */
    @Transactional
    public Map<String, Object> unshareTrip(Long id, AuthUserPrincipal principal) {
        SavedTrip trip = findOwnedTrip(id, principal, "unshare");
        trip.setIsPublic(false);
        trip.setShareUuid(UUID.randomUUID());
        savedTripRepository.save(trip);
        return Map.of("success", true, "message", "Trip is no longer shared");
    }

    /** Feedback actions the ranker understands; anything else is rejected (NS-19). */
    static final Set<String> FEEDBACK_ACTIONS = Set.of("CONFIRMED", "SWAPPED_IN", "SWAPPED_OUT", "DELETED", "VIEWED");
    static final Set<String> FEEDBACK_ITEM_TYPES = Set.of("TRIP", "PLACE", "HOTEL", "ACTIVITY");

    @Transactional
    public Map<String, Object> recordFeedback(Map<String, Object> req, AuthUserPrincipal principal) {
        // NS-19: feedback trains the ranker, so anonymous callers cannot write it.
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        }
        String action = str(req.get("actionType"), "CONFIRMED").toUpperCase();
        String itemType = str(req.get("itemType"), "TRIP").toUpperCase();
        if (!FEEDBACK_ACTIONS.contains(action) || !FEEDBACK_ITEM_TYPES.contains(itemType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported feedback type");
        }
        MlFeedbackLog logEntry = new MlFeedbackLog();
        if (req.get("tripId") != null && String.valueOf(req.get("tripId")).matches("\\d{1,18}")) {
            Long tripId = Long.parseLong(String.valueOf(req.get("tripId")));
            // Only attach feedback to the caller's own trip.
            savedTripRepository.findById(tripId)
                    .filter(t -> Objects.equals(t.getUserId(), principal.getId()))
                    .ifPresent(t -> logEntry.setTripId(t.getId()));
        }
        logEntry.setUserId(principal.getId());
        logEntry.setDestinationCity(str(req.get("destinationCity"), ""));
        logEntry.setItemType(itemType);
        if (req.get("referenceId") != null && String.valueOf(req.get("referenceId")).matches("\\d+")) {
            logEntry.setReferenceId(Long.parseLong(String.valueOf(req.get("referenceId"))));
        }
        logEntry.setActionType(action);
        BigDecimal defaultReward = switch (action) {
            case "CONFIRMED", "SWAPPED_IN" -> new BigDecimal("1.00");
            case "SWAPPED_OUT", "DELETED" -> new BigDecimal("-1.00");
            default -> BigDecimal.ZERO;
        };
        BigDecimal reward = decVal(req.get("rewardSignal"), null, defaultReward);
        logEntry.setRewardSignal(reward.max(BigDecimal.ONE.negate()).min(BigDecimal.ONE));
        if (req.get("contextSnapshot") instanceof Map<?, ?> ctx) {
            logEntry.setContextSnapshot(convertMap(ctx));
        }
        feedbackLogRepository.save(logEntry);
        return Map.of("success", true, "message", "Feedback logged");
    }

    private List<TripItem> replaceTripItems(Long tripId, Object daysObj) {
        tripItemRepository.deleteByTripId(tripId);
        List<TripItem> newItems = new ArrayList<>();
        if (daysObj instanceof List<?> daysList) {
            for (int dIdx = 0; dIdx < daysList.size(); dIdx++) {
                if (!(daysList.get(dIdx) instanceof Map<?, ?> dayMap)) continue;
                int dayNum = dayMap.get("day") != null
                        ? Integer.parseInt(String.valueOf(dayMap.get("day")))
                        : (dayMap.get("dayNumber") != null ? Integer.parseInt(String.valueOf(dayMap.get("dayNumber"))) : dIdx + 1);
                Object itemsObj = dayMap.get("items") != null ? dayMap.get("items") : dayMap.get("stops");
                if (itemsObj instanceof List<?> itemsList) {
                    for (int sIdx = 0; sIdx < itemsList.size(); sIdx++) {
                        if (!(itemsList.get(sIdx) instanceof Map<?, ?> itemMap)) continue;
                        TripItem item = new TripItem();
                        item.setTripId(tripId);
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
                        item.setEstimatedCostUsd(decVal(itemMap.get("costUSD"), itemMap.get("cost"), decVal(itemMap.get("estimated_cost_usd"), null, BigDecimal.ZERO)));
                        item.setCustomNotes(str(itemMap.get("notes"), str(itemMap.get("custom_notes"), str(itemMap.get("description"), ""))));
                        // Images come from the client; keep only approved ones, otherwise show none.
                        String itemImage = imageUrlPolicy.allowedOrNull(str(itemMap.get("image_url"), str(itemMap.get("image"), "")));
                        item.setImageUrl(itemImage != null ? itemImage : "");
                        newItems.add(item);
                    }
                }
            }
        }
        return tripItemRepository.saveAll(newItems);
    }

    private List<Map<String, Object>> flattenStopsForTracking(SavedTrip trip, List<TripItem> items) {
        if (!items.isEmpty()) {
            return items.stream().map(item -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", item.getId());
                m.put("reference_id", item.getReferenceId());
                m.put("type", item.getItemType().toLowerCase());
                m.put("name", item.getTitle());
                m.put("title", item.getTitle());
                m.put("dayNumber", item.getDayNumber());
                m.put("stopOrder", item.getStopOrder());
                m.put("latitude", item.getLatitude());
                m.put("longitude", item.getLongitude());
                m.put("image_url", item.getImageUrl());
                return m;
            }).toList();
        }

        List<Map<String, Object>> flat = new ArrayList<>();
        if (trip.getItineraryJson() != null && trip.getItineraryJson().get("days") instanceof List<?> daysList) {
            for (Object dObj : daysList) {
                if (!(dObj instanceof Map<?, ?> dMap)) continue;
                Object raw = dMap.get("items") != null ? dMap.get("items") : dMap.get("stops");
                if (raw instanceof List<?> itemList) {
                    for (Object iObj : itemList) {
                        if (iObj instanceof Map<?, ?> iMap) {
                            flat.add(convertMap(iMap));
                        }
                    }
                }
            }
        }
        return flat;
    }

    private Map<String, Object> hydrateTrip(SavedTrip t, List<TripItem> items) {
        String coverImage = "https://images.unsplash.com/photo-1586613835341-78c143aef52c?w=800";
        for (TripItem item : items) {
            if (item.getImageUrl() != null && !item.getImageUrl().isBlank()) {
                coverImage = item.getImageUrl();
                break;
            }
        }

        Object daysPayload = null;
        Object totalRouteDistanceKm = null;
        Object totalDriveMinutes = null;
        if (t.getItineraryJson() != null) {
            daysPayload = t.getItineraryJson().get("days");
            totalRouteDistanceKm = t.getItineraryJson().get("totalRouteDistanceKm");
            totalDriveMinutes = t.getItineraryJson().get("totalDriveMinutes");
        }

        if (!(daysPayload instanceof List<?> rawList) || rawList.isEmpty()) {
            Map<Integer, List<Map<String, Object>>> byDay = new TreeMap<>();
            for (TripItem item : items) {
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
            daysPayload = byDay.entrySet().stream()
                    .map(e -> Map.<String, Object>of("day", e.getKey(), "items", e.getValue()))
                    .toList();
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", t.getId());
        map.put("title", t.getTitle());
        map.put("status", t.getStatus() != null ? t.getStatus() : "SAVED");
        map.put("destination", t.getDestinationCity());
        map.put("destination_city", t.getDestinationCity());
        map.put("startLocation", t.getStartLocation());
        map.put("endLocation", t.getEndLocation());
        map.put("daysCount", t.getDurationDays());
        map.put("duration_days", t.getDurationDays());
        map.put("budget", t.getTargetBudgetUsd());
        map.put("totalEstimatedCost", t.getTotalEstimatedCostUsd());
        map.put("totalRouteDistanceKm", totalRouteDistanceKm != null ? totalRouteDistanceKm : 0.0);
        map.put("totalDriveMinutes", totalDriveMinutes != null ? totalDriveMinutes : 0);
        map.put("partners", t.getPartners());
        map.put("hasVehicle", t.getHasVehicle());
        map.put("vibes", t.getVibes());
        map.put("surpriseReason", t.getSurpriseReason());
        map.put("accommodationDescription", t.getAccommodationDescription());
        map.put("weatherSummary", t.getWeatherSummary());
        map.put("startedAt", t.getStartedAt());
        map.put("completedAt", t.getCompletedAt());
        map.put("currentStopIndex", t.getCurrentStopIndex() != null ? t.getCurrentStopIndex() : 0);
        map.put("lastKnownLat", t.getLastKnownLat());
        map.put("lastKnownLng", t.getLastKnownLng());
        map.put("lastLocationUpdatedAt", t.getLastLocationUpdatedAt());
        map.put("reusedFromTripId", t.getReusedFromTripId());
        map.put("shareUuid", t.getShareUuid() != null ? t.getShareUuid().toString() : null);
        map.put("isPublic", Boolean.TRUE.equals(t.getIsPublic()));
        map.put("cover_image", coverImage);
        map.put("itemCount", items.size());
        map.put("days", daysPayload);
        map.put("created_at", t.getCreatedAt());
        map.put("updated_at", t.getUpdatedAt());
        return map;
    }

    private SavedTrip findOwnedTrip(Long id, AuthUserPrincipal principal, String action) {
        SavedTrip trip = savedTripRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        verifyOwnership(trip, principal, action);
        return trip;
    }

    private void verifyOwnership(SavedTrip trip, AuthUserPrincipal principal, String action) {
        // Fails closed: no caller, or a trip with no recorded owner, is only open to admins.
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        }
        if (principal.isAdmin()) {
            return;
        }
        if (trip.getUserId() == null || !Objects.equals(trip.getUserId(), principal.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to " + action + " this trip");
        }
    }

    private String normalizeStatus(String raw) {
        String upper = raw.trim().toUpperCase();
        if ("PAST".equals(upper)) return "COMPLETED";
        if ("ACTIVE".equals(upper) || "COMPLETED".equals(upper) || "SAVED".equals(upper)) return upper;
        return "SAVED";
    }

    private Map<String, Object> convertMap(Map<?, ?> src) {
        Map<String, Object> converted = new LinkedHashMap<>();
        src.forEach((k, v) -> converted.put(String.valueOf(k), v));
        return converted;
    }

    private double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0;
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1);
        double dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return r * 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    private double coordVal(Object a, Object b) {
        Object val = a != null ? a : b;
        if (val == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "latitude and longitude are required");
        }
        try {
            return Double.parseDouble(String.valueOf(val));
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid GPS coordinates");
        }
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private String str(Object obj, String fallback) {
        if (obj == null) return fallback;
        String s = String.valueOf(obj).trim();
        return s.isBlank() ? fallback : s;
    }

    private int intVal(Object obj, int fallback) {
        if (obj == null) return fallback;
        try {
            return Integer.parseInt(String.valueOf(obj));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private BigDecimal decVal(Object a, Object b, BigDecimal fallback) {
        Object val = a != null ? a : b;
        if (val == null || String.valueOf(val).isBlank()) return fallback;
        try {
            return new BigDecimal(String.valueOf(val));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
