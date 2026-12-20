package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Changes to a saved trip, previewed before they are saved.
 *
 * <p>{@link #propose} works on a copy of the trip and never changes it. {@link #apply} saves exactly
 * what was previewed, and only while the trip and the prices are still the same. Callers pass ids;
 * names, prices and coordinates always come from the database.
 */
@Service
public class TripProposalService {

    /** One change. Which fields are needed depends on the type; see {@link #applyEdit}. */
    public record TripEdit(String type, Integer stopId, Integer day, Long placeId, Long hotelId, Integer count) {}

    static final int MAX_EDITS = 20;
    static final int MAX_DAYS = 7;
    static final int MAX_PLACES_PER_DAY = 8;
    static final int PLACES_PER_ADDED_DAY = 2;
    /** Straight-line limit for places on added days, so one more day doesn't cross the country. */
    static final double NEARBY_KM = 50;
    static final Duration VALID_FOR = Duration.ofHours(2);

    /** Working-copy key; removed before the itinerary is recalculated or stored. */
    private static final String STOP_ID = "_stopId";

    private final SavedTripRepository trips;
    private final TripProposalRepository proposals;
    private final TouristPlaceRepository places;
    private final HotelRepository hotels;
    private final HotelImageRepository hotelImages;
    private final RoomRepository rooms;
    private final AmenityRepository amenities;
    private final TripService tripService;
    private final SmartPlanService planner;
    private final TransactionTemplate transaction;

    public TripProposalService(SavedTripRepository trips, TripProposalRepository proposals,
                               TouristPlaceRepository places, HotelRepository hotels,
                               HotelImageRepository hotelImages, RoomRepository rooms,
                               AmenityRepository amenities, TripService tripService,
                               SmartPlanService planner, PlatformTransactionManager transactionManager) {
        this.trips = trips;
        this.proposals = proposals;
        this.places = places;
        this.hotels = hotels;
        this.hotelImages = hotelImages;
        this.rooms = rooms;
        this.amenities = amenities;
        this.tripService = tripService;
        this.planner = planner;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** The trip as stops with ids, for choosing what to edit. */
    public Map<String, Object> editView(Long tripId, AuthUserPrincipal principal) {
        SavedTrip trip = requireOwner(trips.findById(tripId), principal);
        Draft draft = new Draft(tripService.currentDays(trip));

        List<Map<String, Object>> days = new ArrayList<>();
        for (Day day : draft.days) {
            List<Map<String, Object>> stops = new ArrayList<>();
            for (Map<String, Object> item : day.items) {
                Map<String, Object> stop = new LinkedHashMap<>();
                stop.put("stopId", item.get(STOP_ID));
                stop.put("type", isHotel(item) ? "hotel" : "place");
                stop.put("referenceId", referenceId(item));
                stop.put("name", nameOf(item));
                stop.put("costUSD", costOf(item));
                stop.put("timeSlot", item.get("timeSlot"));
                stops.add(stop);
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("day", day.number);
            out.put("title", day.title);
            out.put("stops", stops);
            days.add(out);
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("tripId", trip.getId());
        view.put("title", trip.getTitle());
        view.put("destination", trip.getDestinationCity());
        view.put("budgetUSD", trip.getTargetBudgetUsd());
        view.put("days", days);
        return view;
    }

    /**
     * Builds the changed trip, recalculates its route and cost, and stores it for {@link #apply}.
     * Replaces any earlier proposal for the trip. Not one transaction: the planner call can be slow.
     */
    public Map<String, Object> propose(Long tripId, List<TripEdit> edits, AuthUserPrincipal principal) {
        SavedTrip trip = requireEditable(requireOwner(trips.findById(tripId), principal));
        List<Map<String, Object>> currentDays = tripService.currentDays(trip);
        String fingerprint = fingerprint(currentDays);
        Draft draft = draftWith(edits, trip, currentDays, principal);

        // The current trip is recalculated too: stored totals may come from another calculation,
        // and comparing them would show differences the edits didn't cause.
        Map<String, Object> before = recalculate(trip, new Draft(currentDays).toPayload());
        Map<String, Object> after = new LinkedHashMap<>(recalculate(trip, draft.toPayload()));
        after.put("days", withOrderedTimes(mapList(after.get("days")), draft.changedDays));

        TripProposal proposal = new TripProposal();
        proposal.setTripId(trip.getId());
        proposal.setUserId(principal.getId());
        proposal.setEdits(edits.stream().map(TripProposalService::toMap).toList());
        proposal.setProposedItinerary(after);
        proposal.setSummary(summarize(trip, draft, before, after));
        proposal.setTripFingerprint(fingerprint);
        proposal.setExpiresAt(Instant.now().plus(VALID_FOR));

        return view(transaction.execute(status -> {
            SavedTrip locked = requireEditable(requireOwner(trips.findAndLockById(tripId), principal));
            requireUnchanged(fingerprint, locked);
            proposals.deleteByTripIdAndStatus(tripId, TripProposal.PENDING);
            return proposals.save(proposal);
        }));
    }

    /** Throws the same errors as {@link #propose} for edits that can't be made, without storing anything. */
    public void check(Long tripId, List<TripEdit> edits, AuthUserPrincipal principal) {
        SavedTrip trip = requireEditable(requireOwner(trips.findById(tripId), principal));
        draftWith(edits, trip, tripService.currentDays(trip), principal);
    }

    private Draft draftWith(List<TripEdit> edits, SavedTrip trip, List<Map<String, Object>> currentDays,
                            AuthUserPrincipal principal) {
        if (edits == null || edits.isEmpty()) throw bad("Choose at least one change");
        if (edits.size() > MAX_EDITS) throw bad("Too many changes at once (maximum " + MAX_EDITS + ")");
        Draft draft = new Draft(currentDays);
        for (TripEdit edit : edits) {
            if (edit == null || edit.type() == null) throw bad("Each change needs a type");
            applyEdit(draft, edit, trip, principal);
        }
        return draft;
    }

    /** Saves a proposal. The trip row is locked, so a double click can't apply it twice. */
    @Transactional
    public Map<String, Object> apply(Long tripId, Long proposalId, AuthUserPrincipal principal) {
        SavedTrip trip = requireEditable(requireOwner(trips.findAndLockById(tripId), principal));
        TripProposal proposal = requirePending(tripId, proposalId, principal);
        if (proposal.getExpiresAt().isBefore(Instant.now())) {
            throw conflict("This preview has expired. Please preview the change again");
        }
        requireUnchanged(proposal.getTripFingerprint(), trip);
        requireStillAvailable(tripService.currentDays(trip), mapList(proposal.getProposedItinerary().get("days")));

        Map<String, Object> saved = tripService.saveItinerary(trip, proposal.getProposedItinerary(), principal.getId());
        proposal.setStatus(TripProposal.APPLIED);
        proposal.setAppliedAt(Instant.now());
        proposals.save(proposal);
        return saved;
    }

    @Transactional
    public void dismiss(Long tripId, Long proposalId, AuthUserPrincipal principal) {
        requireOwner(trips.findAndLockById(tripId), principal);
        proposals.delete(requirePending(tripId, proposalId, principal));
    }

    // ---------------------------------------------------------------- edits

    private void applyEdit(Draft draft, TripEdit edit, SavedTrip trip, AuthUserPrincipal principal) {
        switch (edit.type().trim().toUpperCase(Locale.ROOT)) {
            case "REMOVE_STOP" -> {
                Location at = draft.find(edit.stopId());
                at.day.items.remove(at.item);
                draft.rejected(at.item);
                draft.changed(at.day, "REMOVED", nameOf(at.item), null);
            }
            case "MOVE_STOP" -> {
                Location at = draft.find(edit.stopId());
                if (isHotel(at.item)) throw bad("Use CHANGE_HOTEL to change where you stay");
                Day target = draft.day(edit.day());
                if (target == at.day) throw bad(nameOf(at.item) + " is already on day " + target.number);
                requireSpace(target);
                at.day.items.remove(at.item);
                target.addPlace(at.item);
                draft.changedDays.add(at.day.number);
                draft.changed(target, "MOVED", nameOf(at.item), "Day " + at.day.number);
            }
            case "SWAP_STOP" -> {
                Location at = draft.find(edit.stopId());
                if (isHotel(at.item)) throw bad("Use CHANGE_HOTEL to change where you stay");
                Map<String, Object> added = newPlace(draft, edit.placeId(), trip);
                at.day.items.set(at.day.items.indexOf(at.item), added);
                draft.rejected(at.item);
                draft.changed(at.day, "SWAPPED", nameOf(added), nameOf(at.item));
            }
            case "ADD_STOP" -> {
                Day target = draft.day(edit.day());
                requireSpace(target);
                Map<String, Object> added = newPlace(draft, edit.placeId(), trip);
                target.addPlace(added);
                draft.changed(target, "ADDED", nameOf(added), null);
            }
            case "CHANGE_HOTEL" -> {
                Day target = draft.day(edit.day());
                if (edit.hotelId() == null) throw bad("Choose a hotel");
                Map<String, Object> hotel = hotelItem(edit.hotelId())
                        .orElseThrow(() -> bad("That hotel is not available"));
                Map<String, Object> old = target.hotel();
                if (old != null && edit.hotelId().equals(referenceId(old))) {
                    throw bad("Day " + target.number + " already uses " + nameOf(hotel));
                }
                target.items.removeIf(TripProposalService::isHotel);
                target.items.add(hotel);
                draft.changed(target, "HOTEL", nameOf(hotel), old != null ? nameOf(old) : null);
            }
            case "ADD_DAYS" -> addDays(draft, edit.count(), trip, principal);
            default -> throw bad("Unknown change type");
        }
    }

    private static void requireSpace(Day day) {
        if (day.items.stream().filter(i -> !isHotel(i)).count() >= MAX_PLACES_PER_DAY) {
            throw bad("Day " + day.number + " is already full");
        }
    }

    private void addDays(Draft draft, Integer count, SavedTrip trip, AuthUserPrincipal principal) {
        if (count == null || count < 1) throw bad("Choose how many days to add");
        if (count > MAX_DAYS - draft.days.size()) throw bad("Trips can be at most " + MAX_DAYS + " days long");

        int last = draft.days.stream().mapToInt(d -> d.number).max().orElse(0);
        double budget = trip.getTargetBudgetUsd() != null ? trip.getTargetBudgetUsd().doubleValue() : 0;
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("destination", trip.getDestinationCity());
        req.put("startLocation", trip.getStartLocation());
        req.put("endLocation", trip.getEndLocation());
        req.put("extraDays", count);
        req.put("extraBudget", Math.max(50.0, budget / Math.max(1, draft.days.size()) * count));
        req.put("currentDayCount", Math.max(1, last));
        req.put("hasVehicle", Boolean.TRUE.equals(trip.getHasVehicle()));
        req.put("partners", trip.getPartners() != null ? trip.getPartners() : "Couple");
        if (trip.getVibes() != null && !trip.getVibes().isEmpty()) req.put("vibes", trip.getVibes());
        if (trip.getAccommodationDescription() != null) {
            req.put("accommodationDescription", trip.getAccommodationDescription());
        }
        Set<Long> unwanted = draft.placeIds();
        unwanted.addAll(draft.rejectedPlaceIds);
        req.put("excludePlaceIds", new ArrayList<>(unwanted));
        List<Map<String, Object>> added = mapList(planner.extendPlan(req, principal).get("addedDays"));
        // What the planner leaves open, or picks too far away, is filled with the nearest places.
        Map<String, Object> from = draft.lastStop();
        List<TouristPlace> nearby = places.findByIsActiveTrueOrderByPopularityScoreDesc().stream()
                .filter(p -> Boolean.TRUE.equals(trip.getHasVehicle()) || !Boolean.TRUE.equals(p.getRequiresOwnVehicle()))
                .filter(p -> distanceKm(from, p) <= NEARBY_KM)
                .sorted(Comparator.comparingDouble(p -> distanceKm(from, p)))
                .toList();

        for (int i = 0; i < count; i++) {
            int number = last + i + 1;
            Day day = new Day(number, "Day " + number + " in " + trip.getDestinationCity());
            Map<String, Object> hotel = null;
            for (Map<String, Object> item : mapList(i < added.size() ? added.get(i).get("items") : null)) {
                // The planner only chooses; details come from the database, and anything that isn't
                // there, is already in the trip or was just removed is left out.
                Long ref = referenceId(item);
                if (ref == null) continue;
                if (isHotel(item)) {
                    hotel = hotelItem(ref).orElse(null);
                } else if (!unwanted.contains(ref)) {
                    activePlace(ref).filter(p -> distanceKm(from, p) <= NEARBY_KM).ifPresent(p -> {
                        day.addPlace(placeItem(p));
                        unwanted.add(ref);
                    });
                }
            }
            for (TouristPlace p : nearby) {
                if (day.items.size() >= PLACES_PER_ADDED_DAY) break;
                if (unwanted.add(p.getId())) day.addPlace(placeItem(p));
            }
            if (day.items.isEmpty()) throw bad("There are no more places to add near " + trip.getDestinationCity());
            if (hotel == null) hotel = draft.lastHotel();
            if (hotel != null) day.items.add(hotel);
            draft.days.add(day);
            draft.changed(day, "DAY_ADDED",
                    String.join(", ", day.items.stream().map(TripProposalService::nameOf).toList()), null);
        }
    }

    private static double distanceKm(Map<String, Object> from, TouristPlace to) {
        if (from == null) return 0;
        double lat1 = Math.toRadians(numberOf(from.get("latitude"))), lat2 = Math.toRadians(to.getLatitude().doubleValue());
        double dLng = Math.toRadians(to.getLongitude().doubleValue() - numberOf(from.get("longitude")));
        double h = Math.pow(Math.sin((lat2 - lat1) / 2), 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(dLng / 2), 2);
        return 2 * 6371 * Math.asin(Math.sqrt(h));
    }

    private Map<String, Object> newPlace(Draft draft, Long placeId, SavedTrip trip) {
        if (placeId == null) throw bad("Choose a place");
        TouristPlace place = activePlace(placeId).orElseThrow(() -> bad("That place is not available"));
        if (draft.placeIds().contains(placeId)) throw bad(place.getName() + " is already in this trip");
        if (Boolean.TRUE.equals(place.getRequiresOwnVehicle()) && !Boolean.TRUE.equals(trip.getHasVehicle())) {
            draft.warnings.add(place.getName() + " needs your own vehicle");
        }
        return placeItem(place);
    }

    private Optional<TouristPlace> activePlace(Long id) {
        return places.findById(id).filter(p -> Boolean.TRUE.equals(p.getIsActive()));
    }

    private static Map<String, Object> placeItem(TouristPlace p) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "place");
        item.put("reference_id", p.getId());
        item.put("name", p.getName());
        item.put("title", p.getName());
        item.put("category", p.getCategory());
        item.put("city", p.getCity());
        item.put("latitude", p.getLatitude());
        item.put("longitude", p.getLongitude());
        item.put("durationMins", p.getEstimatedDurationMins());
        item.put("costUSD", p.getEntryFeeUsd());
        item.put("notes", p.getDescription());
        item.put("image_url", p.getImageUrl());
        return item;
    }

    /** Empty unless the hotel is approved, active and has a room to book. */
    private Optional<Map<String, Object>> hotelItem(Long hotelId) {
        return hotels.findById(hotelId)
                .filter(h -> Boolean.TRUE.equals(h.getIsActive()) && "approved".equalsIgnoreCase(h.getStatus()))
                .flatMap(h -> rooms.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(h.getId()).stream()
                        .findFirst().map(room -> hotelItem(h, room.getPricePerNight())));
    }

    private Map<String, Object> hotelItem(Hotel h, BigDecimal price) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "hotel");
        item.put("reference_id", h.getId());
        item.put("name", h.getName());
        item.put("title", h.getName());
        item.put("category", h.getPropertyType());
        item.put("city", h.getCity());
        item.put("starRating", h.getStarRating());
        item.put("tier", SmartPlanService.hotelTier(h, price));
        item.put("amenities", amenities.findNamesByHotelId(h.getId()));
        item.put("latitude", h.getLatitude());
        item.put("longitude", h.getLongitude());
        item.put("timeSlot", "06:30 PM Check-in");
        item.put("durationMins", 60);
        item.put("costUSD", price);
        item.put("notes", HotelService.plainText(h.getDescription()));
        item.put("image_url", hotelImages.findByHotelIdOrderByDisplayOrderAsc(h.getId()).stream()
                .findFirst().map(HotelImage::getImageUrl).orElse(null));
        return item;
    }

    // ---------------------------------------------------------------- preview

    private Map<String, Object> recalculate(SavedTrip trip, List<Map<String, Object>> days) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("destination", trip.getDestinationCity());
        req.put("startLocation", trip.getStartLocation());
        req.put("endLocation", trip.getEndLocation());
        req.put("budget", trip.getTargetBudgetUsd());
        req.put("hasVehicle", trip.getHasVehicle());
        req.put("days", days);
        return planner.recalculateItinerary(req);
    }

    private static final List<String> TIMES = List.of(
            "09:00 AM", "10:30 AM", "12:00 PM", "01:30 PM", "03:00 PM", "04:30 PM", "05:30 PM", "06:00 PM");

    /** The planner reorders stops but keeps their old times, so changed days get times in visiting order. */
    private static List<Map<String, Object>> withOrderedTimes(List<Map<String, Object>> days, Set<Integer> changed) {
        for (Map<String, Object> day : days) {
            if (!changed.contains(intOf(day.get("day")))) continue;
            List<Map<String, Object>> items = mapList(day.get("items"));
            int step = items.stream().filter(i -> !isHotel(i)).count() <= 2 ? 3 : 1;
            int slot = 0;
            for (Map<String, Object> item : items) {
                if (isHotel(item)) continue;
                item.put("timeSlot", TIMES.get(Math.min(slot, TIMES.size() - 1)));
                slot += step;
            }
            day.put("items", items);
        }
        return days;
    }

    private static Map<String, Object> summarize(SavedTrip trip, Draft draft,
                                                 Map<String, Object> before, Map<String, Object> after) {
        Map<String, Object> afterTotals = totals(after);
        List<String> warnings = new ArrayList<>(draft.warnings);
        BigDecimal budget = trip.getTargetBudgetUsd();
        BigDecimal cost = (BigDecimal) afterTotals.get("costUSD");
        if (budget != null && budget.signum() > 0 && cost.compareTo(budget) > 0) {
            warnings.add("This trip would be $" + cost.subtract(budget).setScale(2, RoundingMode.HALF_UP) + " over your budget");
        }
        for (Day day : draft.days) {
            if (draft.changedDays.contains(day.number) && day.items.stream().allMatch(TripProposalService::isHotel)) {
                warnings.add("Day " + day.number + " would have no places to visit");
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("changes", draft.changes);
        summary.put("before", totals(before));
        summary.put("after", afterTotals);
        summary.put("warnings", warnings);
        return summary;
    }

    private static Map<String, Object> totals(Map<String, Object> itinerary) {
        List<Map<String, Object>> days = mapList(itinerary.get("days"));
        BigDecimal cost = days.stream().flatMap(d -> mapList(d.get("items")).stream())
                .map(TripProposalService::costOf).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("costUSD", cost.setScale(2, RoundingMode.HALF_UP));
        totals.put("distanceKm", itinerary.getOrDefault("totalRouteDistanceKm", 0));
        totals.put("driveMinutes", itinerary.getOrDefault("totalDriveMinutes", 0));
        totals.put("days", days.size());
        return totals;
    }

    private static Map<String, Object> view(TripProposal p) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", p.getId());
        out.put("tripId", p.getTripId());
        out.put("status", p.getStatus());
        out.put("expiresAt", p.getExpiresAt());
        out.putAll(p.getSummary());
        out.put("days", p.getProposedItinerary().get("days"));
        return out;
    }

    // ---------------------------------------------------------------- checks

    /** Owner only, admins included: proposals are made on the traveller's own behalf. */
    private static SavedTrip requireOwner(Optional<SavedTrip> found, AuthUserPrincipal principal) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        SavedTrip trip = found.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        if (trip.getUserId() == null || !trip.getUserId().equals(principal.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to change this trip");
        }
        return trip;
    }

    private static SavedTrip requireEditable(SavedTrip trip) {
        if ("COMPLETED".equalsIgnoreCase(trip.getStatus())) throw conflict("Completed trips can't be changed");
        return trip;
    }

    private TripProposal requirePending(Long tripId, Long proposalId, AuthUserPrincipal principal) {
        TripProposal proposal = proposals.findById(proposalId)
                .filter(p -> p.getTripId().equals(tripId) && p.getUserId().equals(principal.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposal not found"));
        if (!TripProposal.PENDING.equals(proposal.getStatus())) throw conflict("This change was already applied");
        return proposal;
    }

    private void requireUnchanged(String fingerprint, SavedTrip trip) {
        if (!fingerprint.equals(fingerprint(tripService.currentDays(trip)))) {
            throw conflict("The trip changed since this preview. Please preview the change again");
        }
    }

    /** Places and hotels the proposal adds must still exist at the price that was shown. */
    private void requireStillAvailable(List<Map<String, Object>> currentDays, List<Map<String, Object>> proposedDays) {
        Set<String> current = new HashSet<>();
        currentDays.forEach(d -> mapList(d.get("items")).forEach(i -> current.add(key(i))));
        for (Map<String, Object> day : proposedDays) {
            for (Map<String, Object> item : mapList(day.get("items"))) {
                Long ref = referenceId(item);
                if (ref == null || current.contains(key(item))) continue;
                Optional<BigDecimal> price = isHotel(item)
                        ? hotelItem(ref).map(TripProposalService::costOf)
                        : activePlace(ref).map(TouristPlace::getEntryFeeUsd);
                if (price.isEmpty()) throw conflict(nameOf(item) + " is no longer available");
                if (price.get().compareTo(costOf(item)) != 0) {
                    throw conflict("The price of " + nameOf(item) + " changed. Please preview the change again");
                }
            }
        }
    }

    /** Changes when the itinerary does, but not when only the live location or the trip name does. */
    static String fingerprint(List<Map<String, Object>> days) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Map<String, Object> day : days) {
                add(digest, "day", day.get("day"), day.get("title"));
                for (Map<String, Object> item : mapList(day.get("items"))) {
                    add(digest, key(item), nameOf(item), costOf(item).stripTrailingZeros().toPlainString(),
                            item.get("timeSlot"), item.get("notes"));
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void add(MessageDigest digest, Object... values) {
        for (Object value : values) {
            byte[] bytes = String.valueOf(value).getBytes(StandardCharsets.UTF_8);
            digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8));
            digest.update(bytes);
        }
    }

    // ---------------------------------------------------------------- working copy

    private record Location(Day day, Map<String, Object> item) {}

    private static final class Day {
        final int number;
        final String title;
        final List<Map<String, Object>> items = new ArrayList<>();

        Day(int number, String title) {
            this.number = number;
            this.title = title;
        }

        Map<String, Object> hotel() {
            return items.stream().filter(TripProposalService::isHotel).findFirst().orElse(null);
        }

        /** Places come before the hotel, which is where the day ends. */
        void addPlace(Map<String, Object> place) {
            int at = 0;
            while (at < items.size() && !isHotel(items.get(at))) at++;
            items.add(at, place);
        }

        Set<Long> placeIds() {
            Set<Long> ids = new HashSet<>();
            items.stream().filter(i -> !isHotel(i)).map(TripProposalService::referenceId)
                    .filter(Objects::nonNull).forEach(ids::add);
            return ids;
        }
    }

    private static final class Draft {
        final List<Day> days = new ArrayList<>();
        final List<Map<String, Object>> changes = new ArrayList<>();
        final Set<String> warnings = new LinkedHashSet<>();
        final Set<Integer> changedDays = new HashSet<>();
        final Set<Long> rejectedPlaceIds = new HashSet<>();

        Draft(List<Map<String, Object>> source) {
            for (int d = 0; d < source.size(); d++) {
                Map<String, Object> raw = source.get(d);
                Integer number = intOf(raw.get("day"));
                Day day = new Day(number != null ? number : d + 1,
                        raw.get("title") != null ? String.valueOf(raw.get("title")) : null);
                for (Map<String, Object> item : mapList(raw.get("items"))) {
                    // Readable and stable for this version of the trip: 203 is day 2, third stop.
                    item.put(STOP_ID, day.number * 100 + day.items.size() + 1);
                    day.items.add(item);
                }
                days.add(day);
            }
        }

        Location find(Integer stopId) {
            if (stopId == null) throw bad("Choose a stop");
            for (Day day : days) {
                for (Map<String, Object> item : day.items) {
                    if (stopId.equals(item.get(STOP_ID))) return new Location(day, item);
                }
            }
            throw bad("Stop " + stopId + " is not in this trip");
        }

        Day day(Integer number) {
            if (number == null) throw bad("Choose a day");
            return days.stream().filter(d -> d.number == number).findFirst()
                    .orElseThrow(() -> bad("This trip has no day " + number));
        }

        Set<Long> placeIds() {
            Set<Long> ids = new HashSet<>();
            days.forEach(d -> ids.addAll(d.placeIds()));
            return ids;
        }

        /** The traveller doesn't want this stop, so ADD_DAYS must not bring it back. */
        void rejected(Map<String, Object> item) {
            if (!isHotel(item) && referenceId(item) != null) rejectedPlaceIds.add(referenceId(item));
        }

        /** The last stop with a known position, or null. */
        Map<String, Object> lastStop() {
            return days.reversed().stream().flatMap(d -> d.items.reversed().stream())
                    .filter(i -> numberOf(i.get("latitude")) != 0 && numberOf(i.get("longitude")) != 0)
                    .findFirst().orElse(null);
        }

        Map<String, Object> lastHotel() {
            for (Day day : days.reversed()) {
                if (day.hotel() != null) {
                    Map<String, Object> copy = new LinkedHashMap<>(day.hotel());
                    copy.remove(STOP_ID);
                    return copy;
                }
            }
            return null;
        }

        void changed(Day day, String type, String name, String from) {
            Map<String, Object> change = new LinkedHashMap<>();
            change.put("type", type);
            change.put("day", day.number);
            change.put("name", name);
            change.put("from", from);
            changes.add(change);
            changedDays.add(day.number);
        }

        List<Map<String, Object>> toPayload() {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Day day : days) {
                Map<String, Object> raw = new LinkedHashMap<>();
                raw.put("day", day.number);
                if (day.title != null) raw.put("title", day.title);
                List<Map<String, Object>> items = mapList(day.items);
                items.forEach(item -> item.remove(STOP_ID));
                raw.put("items", items);
                out.add(raw);
            }
            return out;
        }
    }

    // ---------------------------------------------------------------- helpers

    private static Map<String, Object> toMap(TripEdit e) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", e.type().trim().toUpperCase(Locale.ROOT));
        if (e.stopId() != null) map.put("stopId", e.stopId());
        if (e.day() != null) map.put("day", e.day());
        if (e.placeId() != null) map.put("placeId", e.placeId());
        if (e.hotelId() != null) map.put("hotelId", e.hotelId());
        if (e.count() != null) map.put("count", e.count());
        return map;
    }

    /** Copies of the maps in a list, so callers can change them without touching the source. */
    private static List<Map<String, Object>> mapList(Object value) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> copy = new LinkedHashMap<>();
                    m.forEach((k, v) -> copy.put(String.valueOf(k), v));
                    out.add(copy);
                }
            }
        }
        return out;
    }

    private static boolean isHotel(Map<String, Object> item) {
        return "hotel".equalsIgnoreCase(String.valueOf(item.get("type")));
    }

    private static Long referenceId(Map<String, Object> item) {
        Object ref = item.get("reference_id") != null ? item.get("reference_id") : item.get("id");
        return ref != null && String.valueOf(ref).matches("\\d{1,18}") ? Long.valueOf(String.valueOf(ref)) : null;
    }

    private static String key(Map<String, Object> item) {
        return (isHotel(item) ? "hotel:" : "place:") + referenceId(item);
    }

    private static String nameOf(Map<String, Object> item) {
        Object name = item.get("name") != null ? item.get("name") : item.get("title");
        return name != null ? String.valueOf(name) : "Stop";
    }

    private static BigDecimal costOf(Map<String, Object> item) {
        Object cost = item.get("costUSD") != null ? item.get("costUSD") : item.get("cost");
        try {
            return cost != null ? new BigDecimal(String.valueOf(cost)) : BigDecimal.ZERO;
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private static double numberOf(Object value) {
        try {
            return value != null ? Double.parseDouble(String.valueOf(value)) : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static Integer intOf(Object value) {
        return value != null && String.valueOf(value).matches("\\d{1,4}") ? Integer.valueOf(String.valueOf(value)) : null;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
