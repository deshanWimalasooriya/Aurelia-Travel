package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/**
 * Behavioral customer personalization engine.
 * Observes implicit edits (hotel tier swaps, stop replacements, additions, removals, trip starts/reuses)
 * to learn luxury_affinity_score, avg_preferred_hotel_price, vibe_weights, and preferred_amenities.
 */
@Service
public class UserBehaviorMonitorService {

    private final UserPreferenceProfileRepository profileRepository;
    private final TripBehaviorEventRepository behaviorEventRepository;
    private final MlFeedbackLogRepository feedbackLogRepository;
    private final HotelRepository hotelRepository;
    private final RoomRepository roomRepository;
    private final AmenityRepository amenityRepository;

    public UserBehaviorMonitorService(
            UserPreferenceProfileRepository profileRepository,
            TripBehaviorEventRepository behaviorEventRepository,
            MlFeedbackLogRepository feedbackLogRepository,
            HotelRepository hotelRepository,
            RoomRepository roomRepository,
            AmenityRepository amenityRepository
    ) {
        this.profileRepository = profileRepository;
        this.behaviorEventRepository = behaviorEventRepository;
        this.feedbackLogRepository = feedbackLogRepository;
        this.hotelRepository = hotelRepository;
        this.roomRepository = roomRepository;
        this.amenityRepository = amenityRepository;
    }

    @Transactional
    public UserPreferenceProfile getOrCreateProfile(Long userId) {
        return profileRepository.findById(userId).orElseGet(() -> {
            UserPreferenceProfile profile = new UserPreferenceProfile();
            profile.setUserId(userId);
            return profileRepository.save(profile);
        });
    }

    public Map<String, Object> getProfileInsights(Long userId) {
        UserPreferenceProfile profile = getOrCreateProfile(userId);
        return toProfileMap(profile);
    }

    @Transactional
    public Map<String, Object> resetProfile(Long userId) {
        UserPreferenceProfile profile = getOrCreateProfile(userId);
        profile.setLuxuryAffinityScore(0.5);
        profile.setAvgPreferredHotelPrice(null);
        profile.setVibeWeights(UserPreferenceProfile.defaultVibeWeights());
        profile.setPreferredAmenities(new LinkedHashMap<>());
        profile.setTotalEditsTracked(0);
        profile.setUpdatedAt(Instant.now());
        profileRepository.save(profile);
        return toProfileMap(profile);
    }

    /**
     * Compares previous trip days against updated trip days and learns implicit user preferences.
     */
    @Transactional
    public Map<String, Object> observeTripCustomization(
            Long userId,
            Long tripId,
            String destinationCity,
            List<Map<String, Object>> previousDays,
            List<Map<String, Object>> newDays,
            List<Map<String, Object>> explicitEvents
    ) {
        if (userId == null) {
            return Map.of("trackedEvents", 0);
        }

        UserPreferenceProfile profile = getOrCreateProfile(userId);
        List<Map<String, Object>> eventsToProcess = new ArrayList<>();

        if (explicitEvents != null && !explicitEvents.isEmpty()) {
            eventsToProcess.addAll(explicitEvents);
        } else {
            eventsToProcess.addAll(detectItemDiffs(previousDays, newDays));
        }

        int count = 0;
        List<String> learnedNotes = new ArrayList<>();

        for (Map<String, Object> ev : eventsToProcess) {
            String eventType = String.valueOf(ev.getOrDefault("eventType", "PLACE_SWAP")).toUpperCase();
            Map<String, Object> prevItem = asMap(ev.get("previousItem"));
            Map<String, Object> newItem = asMap(ev.get("newItem"));

            Map<String, Object> signals = new LinkedHashMap<>();
            double priceDelta = 0.0;
            int tierDelta = 0;

            if ("HOTEL_SWAP".equals(eventType)) {
                HotelSignalResult hRes = applyHotelSwapLearning(profile, prevItem, newItem);
                priceDelta = hRes.priceDelta;
                tierDelta = hRes.tierDelta;
                signals.putAll(hRes.signals);
                if (!hRes.note.isBlank()) learnedNotes.add(hRes.note);
                logMlReward(userId, tripId, destinationCity, "HOTEL", prevItem, newItem);
            } else if ("PLACE_SWAP".equals(eventType) || "PLACE_ADD".equals(eventType) || "PLACE_REMOVE".equals(eventType)) {
                String vibeNote = applyPlaceVibeLearning(profile, eventType, prevItem, newItem, signals);
                if (!vibeNote.isBlank()) learnedNotes.add(vibeNote);
                logMlReward(userId, tripId, destinationCity, "PLACE", prevItem, newItem);
            } else if ("VIBE_CHANGE".equals(eventType)) {
                Object chosenVibes = ev.get("vibes");
                if (chosenVibes instanceof List<?> list) {
                    for (Object v : list) {
                        boostVibeWeight(profile, String.valueOf(v).toLowerCase(), 0.08);
                    }
                    signals.put("boostedVibes", chosenVibes);
                }
            }

            TripBehaviorEvent eventRow = new TripBehaviorEvent();
            eventRow.setUserId(userId);
            eventRow.setTripId(tripId);
            eventRow.setEventType(eventType);
            eventRow.setPreviousItemJson(prevItem);
            eventRow.setNewItemJson(newItem);
            eventRow.setPriceDelta(round2(priceDelta));
            eventRow.setTierDelta(tierDelta);
            eventRow.setInferredSignals(signals);
            behaviorEventRepository.save(eventRow);

            profile.setTotalEditsTracked((profile.getTotalEditsTracked() != null ? profile.getTotalEditsTracked() : 0) + 1);
            count++;
        }

        profile.setUpdatedAt(Instant.now());
        profileRepository.save(profile);

        Map<String, Object> result = new LinkedHashMap<>(toProfileMap(profile));
        result.put("trackedEvents", count);
        result.put("learnedNotes", learnedNotes);
        return result;
    }

    @Transactional
    public void recordLifecycleEvent(Long userId, Long tripId, String eventType, Map<String, Object> metadata) {
        if (userId == null) return;
        TripBehaviorEvent eventRow = new TripBehaviorEvent();
        eventRow.setUserId(userId);
        eventRow.setTripId(tripId);
        eventRow.setEventType(eventType);
        eventRow.setInferredSignals(metadata != null ? metadata : Map.of());
        behaviorEventRepository.save(eventRow);
    }

    private HotelSignalResult applyHotelSwapLearning(
            UserPreferenceProfile profile,
            Map<String, Object> prevItem,
            Map<String, Object> newItem
    ) {
        HotelMeta oldMeta = resolveHotelMeta(prevItem);
        HotelMeta newMeta = resolveHotelMeta(newItem);

        double priceDelta = newMeta.price - oldMeta.price;
        int tierDelta = newMeta.tier - oldMeta.tier;

        double targetLuxury;
        if (tierDelta > 0 || priceDelta >= 20.0) {
            targetLuxury = Math.min(1.0, Math.max(0.75, 0.70 + (tierDelta * 0.12) + (priceDelta / 220.0)));
        } else if (tierDelta < 0 || priceDelta <= -20.0) {
            targetLuxury = Math.max(0.0, Math.min(0.35, 0.35 + (tierDelta * 0.12) + (priceDelta / 220.0)));
        } else {
            targetLuxury = newMeta.tier >= 3 ? 0.72 : (newMeta.tier == 1 ? 0.28 : 0.50);
        }

        double currentLux = profile.getLuxuryAffinityScore() != null ? profile.getLuxuryAffinityScore() : 0.5;
        double updatedLux = clamp(0.70 * currentLux + 0.30 * targetLuxury, 0.0, 1.0);
        profile.setLuxuryAffinityScore(round3(updatedLux));

        // Update rolling average preferred hotel price
        double prevAvg = profile.getAvgPreferredHotelPrice() != null ? profile.getAvgPreferredHotelPrice() : newMeta.price;
        double updatedAvg = 0.65 * prevAvg + 0.35 * newMeta.price;
        profile.setAvgPreferredHotelPrice(round2(updatedAvg));

        // Boost luxury vibe if upgraded
        if (priceDelta > 15.0 || tierDelta > 0) {
            boostVibeWeight(profile, "luxury", 0.12);
        }

        // Extract amenities present on the newly chosen hotel that were not on the old hotel
        Map<String, Double> amenityMap = profile.getPreferredAmenities() != null
                ? new LinkedHashMap<>(profile.getPreferredAmenities())
                : new LinkedHashMap<>();

        List<String> newlyFavored = new ArrayList<>();
        for (String amenity : newMeta.amenities) {
            String key = normalizeAmenityKey(amenity);
            if (!oldMeta.amenities.contains(amenity)) {
                double cur = amenityMap.getOrDefault(key, 0.35);
                amenityMap.put(key, round3(clamp(cur + 0.22, 0.0, 1.0)));
                newlyFavored.add(amenity);
            } else {
                double cur = amenityMap.getOrDefault(key, 0.40);
                amenityMap.put(key, round3(clamp(cur + 0.08, 0.0, 1.0)));
            }
        }
        profile.setPreferredAmenities(amenityMap);

        Map<String, Object> signals = new LinkedHashMap<>();
        signals.put("oldLuxuryScore", currentLux);
        signals.put("newLuxuryScore", round3(updatedLux));
        signals.put("avgPreferredHotelPrice", round2(updatedAvg));
        signals.put("boostedAmenities", newlyFavored);

        String note = "";
        if (priceDelta > 15.0 || tierDelta > 0) {
            note = String.format("Upgraded to %s — boosted luxury preference & favored amenities", newMeta.name);
        } else if (priceDelta < -15.0 || tierDelta < 0) {
            note = String.format("Switched to value stay %s — calibrated budget comfort preference", newMeta.name);
        }
        return new HotelSignalResult(priceDelta, tierDelta, signals, note);
    }

    private String applyPlaceVibeLearning(
            UserPreferenceProfile profile,
            String eventType,
            Map<String, Object> prevItem,
            Map<String, Object> newItem,
            Map<String, Object> signals
    ) {
        List<String> oldVibes = inferVibesFromPlace(prevItem);
        List<String> newVibes = inferVibesFromPlace(newItem);

        if ("PLACE_REMOVE".equals(eventType)) {
            for (String v : oldVibes) {
                boostVibeWeight(profile, v, -0.08);
            }
            signals.put("decreasedVibes", oldVibes);
            return "";
        }

        for (String v : oldVibes) {
            if (!newVibes.contains(v)) {
                boostVibeWeight(profile, v, -0.06);
            }
        }
        for (String v : newVibes) {
            boostVibeWeight(profile, v, 0.14);
        }
        signals.put("boostedVibes", newVibes);
        signals.put("decreasedVibes", oldVibes.stream().filter(v -> !newVibes.contains(v)).toList());
        if (!newVibes.isEmpty()) {
            return "Learned stronger affinity for " + String.join(" & ", newVibes) + " experiences";
        }
        return "";
    }

    private List<Map<String, Object>> detectItemDiffs(
            List<Map<String, Object>> prevDays,
            List<Map<String, Object>> newDays
    ) {
        List<Map<String, Object>> diffs = new ArrayList<>();
        if (prevDays == null || prevDays.isEmpty() || newDays == null) {
            return diffs;
        }

        List<Map<String, Object>> oldHotels = flattenByType(prevDays, "hotel");
        List<Map<String, Object>> newHotels = flattenByType(newDays, "hotel");
        for (int i = 0; i < Math.min(oldHotels.size(), newHotels.size()); i++) {
            if (!sameItem(oldHotels.get(i), newHotels.get(i))) {
                diffs.add(Map.of(
                        "eventType", "HOTEL_SWAP",
                        "previousItem", oldHotels.get(i),
                        "newItem", newHotels.get(i)
                ));
            }
        }

        List<Map<String, Object>> oldPlaces = flattenByType(prevDays, "place");
        List<Map<String, Object>> newPlaces = flattenByType(newDays, "place");
        List<Map<String, Object>> removed = oldPlaces.stream()
                .filter(op -> newPlaces.stream().noneMatch(np -> sameItem(op, np)))
                .toList();
        List<Map<String, Object>> added = newPlaces.stream()
                .filter(np -> oldPlaces.stream().noneMatch(op -> sameItem(np, op)))
                .toList();

        int paired = Math.min(removed.size(), added.size());
        for (int i = 0; i < paired; i++) {
            diffs.add(Map.of(
                    "eventType", "PLACE_SWAP",
                    "previousItem", removed.get(i),
                    "newItem", added.get(i)
            ));
        }
        for (int i = paired; i < added.size(); i++) {
            diffs.add(Map.of("eventType", "PLACE_ADD", "newItem", added.get(i)));
        }
        for (int i = paired; i < removed.size(); i++) {
            diffs.add(Map.of("eventType", "PLACE_REMOVE", "previousItem", removed.get(i)));
        }
        return diffs;
    }

    private List<Map<String, Object>> flattenByType(List<Map<String, Object>> days, String expectedType) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> day : days) {
            Object raw = day.get("items") != null ? day.get("items") : day.get("stops");
            if (!(raw instanceof List<?> items)) continue;
            for (Object itemObj : items) {
                if (!(itemObj instanceof Map<?, ?> m)) continue;
                String t = String.valueOf(m.get("type") != null ? m.get("type") : "place").toLowerCase();
                if (expectedType.equals(t)) {
                    Map<String, Object> copy = new LinkedHashMap<>();
                    m.forEach((k, v) -> copy.put(String.valueOf(k), v));
                    list.add(copy);
                }
            }
        }
        return list;
    }

    private boolean sameItem(Map<String, Object> a, Map<String, Object> b) {
        Object refA = a.get("reference_id") != null ? a.get("reference_id") : a.get("id");
        Object refB = b.get("reference_id") != null ? b.get("reference_id") : b.get("id");
        if (refA != null && refB != null && String.valueOf(refA).equals(String.valueOf(refB))) {
            return true;
        }
        String nameA = String.valueOf(a.getOrDefault("name", a.getOrDefault("title", ""))).trim();
        String nameB = String.valueOf(b.getOrDefault("name", b.getOrDefault("title", ""))).trim();
        return !nameA.isBlank() && nameA.equalsIgnoreCase(nameB);
    }

    private HotelMeta resolveHotelMeta(Map<String, Object> item) {
        if (item == null || item.isEmpty()) {
            return new HotelMeta("Unknown", 145.0, 2, Set.of());
        }
        String name = String.valueOf(item.getOrDefault("name", item.getOrDefault("title", "Hotel")));
        double price = numVal(item.get("pricePerNight"), item.get("costUSD"), item.get("cost"), 145.0);
        int stars = (int) numVal(item.get("starRating"), item.get("star_rating"), null, price >= 190 ? 5 : 4);
        Set<String> amenities = new LinkedHashSet<>();

        Object rawAmenities = item.get("amenities");
        if (rawAmenities instanceof List<?> list) {
            list.forEach(a -> amenities.add(String.valueOf(a)));
        }

        Object ref = item.get("reference_id") != null ? item.get("reference_id") : item.get("id");
        if (ref != null && String.valueOf(ref).matches("\\d+")) {
            long hotelId = Long.parseLong(String.valueOf(ref));
            hotelRepository.findById(hotelId).ifPresent(h -> {
                if (h.getStarRating() != null) {
                    // Use DB truth
                }
                List<Room> rooms = roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(hotelId);
                if (!rooms.isEmpty() && price == 145.0) {
                    // fallback price if not supplied
                }
                List<String> dbAmenities = amenityRepository.findNamesByHotelId(hotelId);
                amenities.addAll(dbAmenities);
            });
        }

        // Also infer amenities from notes/description
        String notes = (String.valueOf(item.getOrDefault("notes", "")) + " " + String.valueOf(item.getOrDefault("description", ""))).toLowerCase();
        if (notes.contains("infinity pool")) amenities.add("Infinity Pool");
        if (notes.contains("spa") || notes.contains("ayurveda")) amenities.add("Spa & Ayurveda");
        if (notes.contains("beach")) amenities.add("Beachfront Access");
        if (notes.contains("mountain") || notes.contains("tea")) amenities.add("Mountain View");

        int tier = (stars >= 5 || price >= 185.0) ? 3 : (price >= 120.0 ? 2 : 1);
        return new HotelMeta(name, price, tier, amenities);
    }

    private List<String> inferVibesFromPlace(Map<String, Object> item) {
        if (item == null || item.isEmpty()) return List.of();
        String cat = String.valueOf(item.getOrDefault("category", "")).toLowerCase();
        String text = (cat + " " + item.getOrDefault("name", item.getOrDefault("title", "")) + " " + item.getOrDefault("notes", "")).toLowerCase();
        Set<String> vibes = new LinkedHashSet<>();

        if (text.contains("beach") || text.contains("reef") || text.contains("surf") || text.contains("cove") || text.contains("ocean")) {
            vibes.add("beach");
            vibes.add("chill");
        }
        if (text.contains("spa") || text.contains("relax") || text.contains("chill") || text.contains("cafe") || text.contains("lake") || text.contains("tea lounge")) {
            vibes.add("chill");
            vibes.add("calm");
        }
        if (text.contains("hike") || text.contains("trek") || text.contains("adventure") || text.contains("peak") || text.contains("climb") || text.contains("safari")) {
            vibes.add("adventure");
            vibes.add("nature");
        }
        if (text.contains("temple") || text.contains("fort") || text.contains("museum") || text.contains("culture") || text.contains("history")) {
            vibes.add("culture");
        }
        if (text.contains("nature") || text.contains("garden") || text.contains("waterfall") || text.contains("forest")) {
            vibes.add("nature");
        }
        if (text.contains("sunset") || text.contains("romantic")) {
            vibes.add("romantic");
        }
        if (vibes.isEmpty() && !cat.isBlank()) {
            vibes.add(cat);
        }
        return List.copyOf(vibes);
    }

    private void boostVibeWeight(UserPreferenceProfile profile, String vibeKey, double delta) {
        Map<String, Double> weights = profile.getVibeWeights() != null
                ? new LinkedHashMap<>(profile.getVibeWeights())
                : UserPreferenceProfile.defaultVibeWeights();
        String normalized = vibeKey.trim().toLowerCase();
        if (normalized.isBlank()) return;
        double current = weights.getOrDefault(normalized, 0.5);
        weights.put(normalized, round3(clamp(current + delta, 0.05, 1.0)));
        profile.setVibeWeights(weights);
    }

    private void logMlReward(
            Long userId,
            Long tripId,
            String city,
            String itemType,
            Map<String, Object> prevItem,
            Map<String, Object> newItem
    ) {
        if (prevItem != null && !prevItem.isEmpty()) {
            MlFeedbackLog outLog = new MlFeedbackLog();
            outLog.setUserId(userId);
            outLog.setTripId(tripId);
            outLog.setDestinationCity(city);
            outLog.setItemType(itemType);
            Object ref = prevItem.get("reference_id") != null ? prevItem.get("reference_id") : prevItem.get("id");
            if (ref != null && String.valueOf(ref).matches("\\d+")) {
                outLog.setReferenceId(Long.parseLong(String.valueOf(ref)));
            }
            outLog.setActionType("SWAPPED_OUT");
            outLog.setRewardSignal(new BigDecimal("-1.00"));
            feedbackLogRepository.save(outLog);
        }
        if (newItem != null && !newItem.isEmpty()) {
            MlFeedbackLog inLog = new MlFeedbackLog();
            inLog.setUserId(userId);
            inLog.setTripId(tripId);
            inLog.setDestinationCity(city);
            inLog.setItemType(itemType);
            Object ref = newItem.get("reference_id") != null ? newItem.get("reference_id") : newItem.get("id");
            if (ref != null && String.valueOf(ref).matches("\\d+")) {
                inLog.setReferenceId(Long.parseLong(String.valueOf(ref)));
            }
            inLog.setActionType("SWAPPED_IN");
            inLog.setRewardSignal(new BigDecimal("1.00"));
            feedbackLogRepository.save(inLog);
        }
    }

    public Map<String, Object> toProfileMap(UserPreferenceProfile profile) {
        double lux = profile.getLuxuryAffinityScore() != null ? profile.getLuxuryAffinityScore() : 0.5;
        String comfortTier = lux >= 0.65 ? "Luxury Stays" : (lux <= 0.35 ? "Budget Friendly" : "Balanced Comfort");

        Map<String, Double> vibeWeights = profile.getVibeWeights() != null
                ? profile.getVibeWeights()
                : UserPreferenceProfile.defaultVibeWeights();
        List<Map<String, Object>> topVibes = vibeWeights.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(3)
                .map(e -> Map.<String, Object>of(
                        "name", capitalize(e.getKey()),
                        "score", round2(e.getValue())
                ))
                .toList();

        Map<String, Double> amenities = profile.getPreferredAmenities() != null
                ? profile.getPreferredAmenities()
                : Map.of();
        List<String> topAmenities = amenities.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(4)
                .map(e -> capitalize(e.getKey().replace("_", " ")))
                .toList();

        String topVibeName = topVibes.isEmpty() ? "Chill" : String.valueOf(topVibes.get(0).get("name"));
        boolean hasLearned = (profile.getTotalEditsTracked() != null && profile.getTotalEditsTracked() > 0) || Math.abs(lux - 0.5) >= 0.08;
        String summaryLabel = hasLearned
                ? String.format("Personalized: %s · %s Vibe", comfortTier, topVibeName)
                : "Default Balanced Profile";

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", profile.getUserId());
        map.put("luxury_affinity_score", round3(lux));
        map.put("luxuryAffinityScore", round3(lux));
        map.put("avg_preferred_hotel_price", profile.getAvgPreferredHotelPrice());
        map.put("avgPreferredHotelPrice", profile.getAvgPreferredHotelPrice());
        map.put("vibe_weights", vibeWeights);
        map.put("vibeWeights", vibeWeights);
        map.put("preferred_amenities", amenities);
        map.put("preferredAmenities", amenities);
        map.put("totalEditsTracked", profile.getTotalEditsTracked() != null ? profile.getTotalEditsTracked() : 0);
        map.put("comfortTier", comfortTier);
        map.put("topVibes", topVibes);
        map.put("topAmenities", topAmenities);
        map.put("hasLearnedSignals", hasLearned);
        map.put("summaryLabel", summaryLabel);
        map.put("updatedAt", profile.getUpdatedAt());
        return map;
    }

    private Map<String, Object> asMap(Object obj) {
        if (obj instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(String.valueOf(k), v));
            return out;
        }
        return Map.of();
    }

    private double numVal(Object a, Object b, Object c, double fallback) {
        Object val = a != null ? a : (b != null ? b : c);
        if (val == null) return fallback;
        try {
            return Double.parseDouble(String.valueOf(val));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private String normalizeAmenityKey(String raw) {
        return raw.trim().toLowerCase().replace("&", "").replaceAll("\\s+", "_").replaceAll("_+", "_");
    }

    private String capitalize(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String[] parts = raw.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isBlank()) continue;
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1).toLowerCase());
        }
        return sb.toString();
    }

    private double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    private record HotelMeta(String name, double price, int tier, Set<String> amenities) {}
    private record HotelSignalResult(double priceDelta, int tierDelta, Map<String, Object> signals, String note) {}
}
