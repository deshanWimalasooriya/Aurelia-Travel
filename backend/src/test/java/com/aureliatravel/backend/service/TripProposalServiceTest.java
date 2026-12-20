package com.aureliatravel.backend.service;

import com.aureliatravel.backend.client.MlServiceClient;
import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.TripProposalService.TripEdit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Trip changes are previewed first, saved only on Apply, and only for the trip's owner. */
class TripProposalServiceTest {

    private static final long TRIP = 5L;

    private final AuthUserPrincipal owner = new AuthUserPrincipal(7L, "o@example.com", "USER", "O", "O");
    private final AuthUserPrincipal stranger = new AuthUserPrincipal(8L, "s@example.com", "USER", "S", "S");
    private final AuthUserPrincipal admin = new AuthUserPrincipal(1L, "a@example.com", "ADMIN", "A", "A");

    private final SavedTripRepository trips = mock(SavedTripRepository.class);
    private final TripProposalRepository proposals = mock(TripProposalRepository.class);
    private final TouristPlaceRepository places = mock(TouristPlaceRepository.class);
    private final HotelRepository hotels = mock(HotelRepository.class);
    private final RoomRepository rooms = mock(RoomRepository.class);
    private final HotelImageRepository images = mock(HotelImageRepository.class);
    private final AmenityRepository amenities = mock(AmenityRepository.class);
    private final MlServiceClient ml = mock(MlServiceClient.class);
    private final UserBehaviorMonitorService behavior = mock(UserBehaviorMonitorService.class);

    private final Map<Long, TripProposal> stored = new HashMap<>();
    private SavedTrip trip;
    private SmartPlanService planner;
    private TripProposalService service;

    @BeforeEach
    void setUp() {
        TripItemRepository items = mock(TripItemRepository.class);
        when(items.findByTripIdOrderByDayNumberAscStopOrderAsc(any())).thenReturn(List.of());
        when(items.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        when(trips.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(proposals.save(any())).thenAnswer(inv -> {
            TripProposal p = inv.getArgument(0);
            if (p.getId() == null) p.setId(100L + stored.size());
            stored.put(p.getId(), p);
            return p;
        });
        when(proposals.findById(any())).thenAnswer(inv -> Optional.ofNullable(stored.get(inv.<Long>getArgument(0))));
        // The ML service is down: the Java calculation is used, so totals here are real ones.
        when(ml.recalculateTrip(any())).thenThrow(new IllegalStateException("offline"));
        when(ml.extendTrip(any())).thenThrow(new IllegalStateException("offline"));

        place(10, "Nine Arches", "0");
        place(11, "Little Adams Peak", "0");
        place(12, "Tea Factory", "7");
        place(13, "Ravana Falls", "3");
        hotel(1, "Mountain Villa", "approved", "185");
        hotel(6, "Ridge Cabins", "approved", "135");
        hotel(13, "Not Approved Inn", "pending", "80");
        hotel(14, "No Rooms Hotel", "approved", null);

        trip = new SavedTrip();
        trip.setId(TRIP);
        trip.setUserId(7L);
        trip.setTitle("Ella");
        trip.setDestinationCity("Ella");
        trip.setTargetBudgetUsd(new BigDecimal("600"));
        trip.setItineraryJson(new LinkedHashMap<>(Map.of("days", List.of(
                Map.of("day", 1, "title", "Arrive", "items", List.of(
                        stop("place", 10, "Nine Arches", 0), stop("place", 11, "Little Adams Peak", 0),
                        stop("hotel", 1, "Mountain Villa", 185))),
                Map.of("day", 2, "title", "Explore", "items", List.of(
                        stop("place", 12, "Tea Factory", 7), stop("hotel", 1, "Mountain Villa", 185)))))));
        when(trips.findById(TRIP)).thenAnswer(inv -> Optional.of(trip));
        when(trips.findAndLockById(TRIP)).thenAnswer(inv -> Optional.of(trip));

        planner = new SmartPlanService(ml, hotels, images, rooms, amenities, places, behavior);
        TripService tripService = new TripService(trips, items, mock(MlFeedbackLogRepository.class), planner, behavior);
        service = new TripProposalService(trips, proposals, places, hotels, images, rooms, amenities,
                tripService, planner, mock(PlatformTransactionManager.class));
    }

    private static Map<String, Object> stop(String type, int ref, String name, int cost) {
        return Map.of("type", type, "reference_id", ref, "name", name, "costUSD", cost,
                "latitude", 6.87 + ref / 1000.0, "longitude", 81.04, "timeSlot", "09:30 AM");
    }

    private TouristPlace place(long id, String name, String fee) {
        TouristPlace p = new TouristPlace();
        p.setId(id);
        p.setName(name);
        p.setCity("Ella");
        p.setEntryFeeUsd(new BigDecimal(fee));
        p.setLatitude(new BigDecimal("6.87"));
        p.setLongitude(new BigDecimal("81.05"));
        p.setIsActive(true);
        when(places.findById(id)).thenReturn(Optional.of(p));
        return p;
    }

    private Hotel hotel(long id, String name, String status, String price) {
        Hotel h = new Hotel();
        h.setId(id);
        h.setName(name);
        h.setCity("Ella");
        h.setStatus(status);
        h.setIsActive(true);
        h.setLatitude(new BigDecimal("6.87"));
        h.setLongitude(new BigDecimal("81.05"));
        when(hotels.findById(id)).thenReturn(Optional.of(h));
        setPrice(id, price);
        return h;
    }

    private void setPrice(long hotelId, String price) {
        List<Room> list = new ArrayList<>();
        if (price != null) {
            Room room = new Room();
            room.setPricePerNight(new BigDecimal(price));
            list.add(room);
        }
        when(rooms.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(hotelId)).thenReturn(list);
    }

    private static TripEdit remove(int stopId) { return new TripEdit("REMOVE_STOP", stopId, null, null, null, null); }
    private static TripEdit move(int stopId, int day) { return new TripEdit("MOVE_STOP", stopId, day, null, null, null); }
    private static TripEdit swap(int stopId, long place) { return new TripEdit("SWAP_STOP", stopId, null, place, null, null); }
    private static TripEdit add(int day, long place) { return new TripEdit("ADD_STOP", null, day, place, null, null); }
    private static TripEdit hotelOn(int day, long hotel) { return new TripEdit("CHANGE_HOTEL", null, day, null, hotel, null); }
    private static TripEdit addDays(int count) { return new TripEdit("ADD_DAYS", null, null, null, null, count); }

    private Map<String, Object> propose(TripEdit... edits) {
        return service.propose(TRIP, List.of(edits), owner);
    }

    private static Long id(Map<String, Object> proposal) { return (Long) proposal.get("id"); }

    /** Names per day, hotel last. */
    @SuppressWarnings("unchecked")
    private static List<String> names(Object days, int day) {
        Map<String, Object> d = ((List<Map<String, Object>>) days).get(day - 1);
        return ((List<Map<String, Object>>) d.get("items")).stream().map(i -> String.valueOf(i.get("name"))).toList();
    }

    @SuppressWarnings("unchecked")
    private static BigDecimal cost(Map<String, Object> proposal, String when) {
        return (BigDecimal) ((Map<String, Object>) proposal.get(when)).get("costUSD");
    }

    private static void assertStatus(HttpStatus expected, org.junit.jupiter.api.function.Executable call) {
        assertEquals(expected, assertThrows(ResponseStatusException.class, call).getStatusCode());
    }

    @Test
    void proposingDoesNotChangeTheTrip() {
        Map<String, Object> before = trip.getItineraryJson();
        String copy = before.toString();

        propose(remove(102), hotelOn(1, 6));

        assertSame(before, trip.getItineraryJson());
        assertEquals(copy, trip.getItineraryJson().toString());
        verify(trips, never()).save(any());
        verifyNoInteractions(behavior);
    }

    @Test
    void previewShowsCostBeforeAndAfterAndApplySavesThatPreview() {
        Map<String, Object> proposal = propose(hotelOn(1, 6), hotelOn(2, 6));

        assertEquals(new BigDecimal("377.00"), cost(proposal, "before"));
        assertEquals(new BigDecimal("277.00"), cost(proposal, "after"));

        Map<String, Object> saved = service.apply(TRIP, id(proposal), owner);

        assertEquals(proposal.get("days"), trip.getItineraryJson().get("days"));
        assertEquals(0, new BigDecimal("277").compareTo(trip.getTotalEstimatedCostUsd()));
        assertTrue(names(saved.get("days"), 1).contains("Ridge Cabins"));
        assertFalse(trip.getItineraryJson().toString().contains("_stopId"));
        verify(behavior).observeTripCustomization(eq(7L), eq(TRIP), eq("Ella"), any(), any(), isNull());
    }

    @Test
    void stopsCanBeRemovedMovedSwappedAndAdded() {
        assertEquals(List.of("Nine Arches", "Mountain Villa"), names(propose(remove(102)).get("days"), 1));

        Object moved = propose(move(101, 2)).get("days");
        assertEquals(List.of("Little Adams Peak", "Mountain Villa"), names(moved, 1));
        assertEquals(Set.of("Nine Arches", "Tea Factory", "Mountain Villa"), Set.copyOf(names(moved, 2)));

        assertEquals(List.of("Ravana Falls", "Mountain Villa"), names(propose(swap(201, 13)).get("days"), 2));
        assertEquals("Mountain Villa", names(propose(add(2, 13)).get("days"), 2).getLast());
    }

    @Test
    void stopIdsStillFitAfterAnEarlierEditInTheSameProposal() {
        // Removing 101 must not turn 102 into another stop.
        assertEquals(List.of("Mountain Villa"), names(propose(remove(101), remove(102)).get("days"), 1));
    }

    @Test
    @SuppressWarnings("unchecked")
    void changedDaysGetTimesInVisitingOrder() {
        Object days = propose(add(1, 13)).get("days");
        List<Map<String, Object>> items = (List<Map<String, Object>>) ((List<Map<String, Object>>) days).get(0).get("items");
        assertEquals(List.of("09:00 AM", "10:30 AM", "12:00 PM"),
                items.stream().limit(3).map(i -> i.get("timeSlot")).toList());
        List<Map<String, Object>> untouched = (List<Map<String, Object>>) ((List<Map<String, Object>>) days).get(1).get("items");
        assertEquals("09:30 AM", untouched.get(0).get("timeSlot"));
    }

    @Test
    void addedDaysUseDatabaseRecordsNotWhatThePlannerSent() {
        doReturn(new LinkedHashMap<>(Map.of("addedDays", List.of(Map.of("day", 3, "items", List.of(
                Map.of("type", "place", "reference_id", 13, "name", "Renamed", "costUSD", 999),
                Map.of("type", "place", "reference_id", 12, "name", "Already in the trip"),
                Map.of("type", "place", "reference_id", 777, "name", "Does not exist"),
                Map.of("type", "hotel", "reference_id", 13, "name", "Not Approved Inn", "costUSD", 1)))))))
                .when(ml).extendTrip(any());

        Map<String, Object> proposal = propose(addDays(1));

        // The unapproved hotel is replaced by the one from the night before.
        assertEquals(List.of("Ravana Falls", "Mountain Villa"), names(proposal.get("days"), 3));
        assertEquals(new BigDecimal("565.00"), cost(proposal, "after"));
        service.apply(TRIP, id(proposal), owner);
        assertEquals(3, trip.getDurationDays());
    }

    @Test
    void addedDaysStayNearbyAndLeaveOutWhatWasJustRemoved() {
        TouristPlace far = place(40, "Across The Country", "0");
        far.setLatitude(new BigDecimal("9.66"));
        List<TouristPlace> all = List.of(far, places.findById(10L).get(), places.findById(13L).get());
        when(places.findByIsActiveTrueOrderByPopularityScoreDesc()).thenReturn(all);
        doReturn(new LinkedHashMap<>(Map.of("addedDays", List.of(Map.of("day", 3, "items", List.of(
                Map.of("type", "place", "reference_id", 10, "name", "Nine Arches"),
                Map.of("type", "place", "reference_id", 40, "name", "Across The Country")))))))
                .when(ml).extendTrip(any());

        assertEquals(List.of("Ravana Falls", "Mountain Villa"),
                names(propose(remove(101), addDays(1)).get("days"), 3));
    }

    @Test
    void tripsCannotGrowBeyondTheLimitOrWithoutPlaces() {
        assertStatus(HttpStatus.BAD_REQUEST, () -> propose(addDays(6)));
        assertStatus(HttpStatus.BAD_REQUEST, () -> propose(addDays(0)));
        assertStatus(HttpStatus.BAD_REQUEST, () -> propose(addDays(1))); // the planner found nothing
    }

    @Test
    void unavailableOrUnknownChoicesAreRefused() {
        place(20, "Closed Place", "0").setIsActive(false);
        for (TripEdit edit : List.of(
                hotelOn(1, 13), hotelOn(1, 14), hotelOn(1, 999), hotelOn(1, 1), hotelOn(9, 6),
                add(1, 20), add(1, 999), add(1, 12), add(9, 13),
                remove(999), move(101, 1), move(103, 2), swap(103, 13), swap(101, 12),
                new TripEdit("SAVE_EVERYTHING", null, null, null, null, null),
                new TripEdit("REMOVE_STOP", null, null, null, null, null),
                new TripEdit(null, null, null, null, null, null))) {
            assertStatus(HttpStatus.BAD_REQUEST, () -> propose(edit));
        }
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.propose(TRIP, List.of(), owner));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.propose(TRIP, null, owner));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.propose(TRIP, Collections.nCopies(21, remove(101)), owner));
        assertTrue(stored.isEmpty());
    }

    @Test
    void onlyTheOwnerCanSeeProposeApplyOrDismiss() {
        Long proposal = id(propose(remove(101)));
        for (AuthUserPrincipal other : List.of(stranger, admin)) {
            assertStatus(HttpStatus.FORBIDDEN, () -> service.editView(TRIP, other));
            assertStatus(HttpStatus.FORBIDDEN, () -> service.propose(TRIP, List.of(remove(101)), other));
            assertStatus(HttpStatus.FORBIDDEN, () -> service.apply(TRIP, proposal, other));
            assertStatus(HttpStatus.FORBIDDEN, () -> service.dismiss(TRIP, proposal, other));
        }
        assertStatus(HttpStatus.UNAUTHORIZED, () -> service.apply(TRIP, proposal, null));
        trip.setUserId(null);
        assertStatus(HttpStatus.FORBIDDEN, () -> service.editView(TRIP, stranger));
        verify(trips, never()).save(any());
    }

    @Test
    void aProposalOnlyWorksOnItsOwnTrip() {
        Long proposal = id(propose(remove(101)));
        SavedTrip other = new SavedTrip();
        other.setId(6L);
        other.setUserId(7L);
        when(trips.findAndLockById(6L)).thenReturn(Optional.of(other));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.apply(6L, proposal, owner));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.apply(TRIP, 12345L, owner));
    }

    @Test
    void aProposalCanBeAppliedOnlyOnce() {
        Long proposal = id(propose(remove(101)));
        service.apply(TRIP, proposal, owner);
        assertStatus(HttpStatus.CONFLICT, () -> service.apply(TRIP, proposal, owner));
        assertStatus(HttpStatus.CONFLICT, () -> service.dismiss(TRIP, proposal, owner));
        verify(trips, times(1)).save(any());
    }

    @Test
    void outdatedProposalsAreRefused() {
        Long proposal = id(propose(remove(101)));
        trip.setItineraryJson(new LinkedHashMap<>(Map.of("days", List.of(
                Map.of("day", 1, "items", List.of(stop("place", 13, "Ravana Falls", 3)))))));
        assertStatus(HttpStatus.CONFLICT, () -> service.apply(TRIP, proposal, owner));
        verify(trips, never()).save(any());
    }

    @Test
    void liveLocationOrANewTitleDoesNotOutdateAProposal() {
        Long proposal = id(propose(remove(101)));
        trip.setLastKnownLat(6.9);
        trip.setCurrentStopIndex(1);
        trip.setTitle("Renamed");
        service.apply(TRIP, proposal, owner);
        assertEquals("Renamed", trip.getTitle());
    }

    @Test
    void expiredProposalsAndCompletedTripsAreRefused() {
        Long proposal = id(propose(remove(101)));
        stored.get(proposal).setExpiresAt(Instant.now().minusSeconds(1));
        assertStatus(HttpStatus.CONFLICT, () -> service.apply(TRIP, proposal, owner));

        Long second = id(propose(remove(101)));
        trip.setStatus("COMPLETED");
        assertStatus(HttpStatus.CONFLICT, () -> service.apply(TRIP, second, owner));
        assertStatus(HttpStatus.CONFLICT, () -> propose(remove(101)));
        verify(trips, never()).save(any());
    }

    @Test
    void aPriceChangeOrClosedHotelStopsTheOldPreview() {
        Long proposal = id(propose(hotelOn(1, 6)));
        setPrice(6, "150");
        assertStatus(HttpStatus.CONFLICT, () -> service.apply(TRIP, proposal, owner));
        setPrice(6, null);
        assertStatus(HttpStatus.CONFLICT, () -> service.apply(TRIP, proposal, owner));
        setPrice(6, "135");
        service.apply(TRIP, proposal, owner);
    }

    @Test
    void warnsAboutBudgetAndEmptyDays() {
        trip.setTargetBudgetUsd(new BigDecimal("300"));
        String warnings = String.valueOf(propose(remove(201)).get("warnings"));
        assertTrue(warnings.contains("$70.00 over your budget"), warnings);
        assertTrue(warnings.contains("Day 2 would have no places to visit"), warnings);
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenATripUsesEveryPlaceInTownTheNearestOthersAreSuggested() {
        TouristPlace used = places.findById(10L).get();
        TouristPlace far = place(40, "Jaffna Fort", "0");
        far.setCity("Jaffna");
        far.setLatitude(new BigDecimal("9.66"));
        TouristPlace near = place(41, "Gregory Lake", "0");
        near.setCity("Nuwara Eliya");
        when(places.findByCityIgnoreCaseAndIsActiveTrueOrderByPopularityScoreDesc("Ella")).thenReturn(List.of(used));
        when(places.findByIsActiveTrueOrderByPopularityScoreDesc()).thenReturn(List.of(far, used, near));

        List<Map<String, Object>> found = (List<Map<String, Object>>)
                planner.getAlternatives("Ella", "place", List.of(10L), null).get("data");

        assertEquals(List.of("Gregory Lake", "Jaffna Fort"), found.stream().map(p -> p.get("name")).toList());
        assertEquals(List.of(true, true), found.stream().map(p -> p.get("otherCity")).toList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void hotelSuggestionsLeaveOutUnapprovedHotelsAndMadeUpPrices() {
        List<Hotel> approved = List.of(hotels.findById(1L).get(), hotels.findById(14L).get());
        Hotel elsewhere = hotel(30, "Kandy Hotel", "approved", "90");
        elsewhere.setCity("Kandy");
        when(hotels.findByCityIgnoreCaseAndIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("Ella", "approved")).thenReturn(approved);
        when(hotels.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved")).thenReturn(List.of(elsewhere));

        List<Map<String, Object>> found = (List<Map<String, Object>>)
                planner.getAlternatives("Ella", "hotel", List.of(), null).get("data");

        assertEquals(List.of("Mountain Villa", "Kandy Hotel"), found.stream().map(h -> h.get("name")).toList());
        assertEquals(List.of(false, true), found.stream().map(h -> h.get("otherCity")).toList());
        assertEquals(new BigDecimal("185"), found.get(0).get("costUSD"));
    }
}
