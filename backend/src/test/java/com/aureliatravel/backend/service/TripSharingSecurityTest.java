package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.SavedTrip;
import com.aureliatravel.backend.repository.MlFeedbackLogRepository;
import com.aureliatravel.backend.repository.SavedTripRepository;
import com.aureliatravel.backend.repository.TripItemRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** NS-12: share links never expose live location; sharing is owner-controlled; ownership fails closed. */
class TripSharingSecurityTest {

    private SavedTripRepository trips;
    private TripService service;
    private final AuthUserPrincipal owner = new AuthUserPrincipal(7L, "o@example.com", "USER", "O", "O");
    private final AuthUserPrincipal stranger = new AuthUserPrincipal(8L, "s@example.com", "USER", "S", "S");
    private final AuthUserPrincipal admin = new AuthUserPrincipal(1L, "a@example.com", "ADMIN", "A", "A");

    @BeforeEach
    void setUp() {
        trips = mock(SavedTripRepository.class);
        TripItemRepository items = mock(TripItemRepository.class);
        when(items.findByTripIdOrderByDayNumberAscStopOrderAsc(any())).thenReturn(List.of());
        when(trips.save(any(SavedTrip.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new TripService(trips, items, mock(MlFeedbackLogRepository.class),
                mock(SmartPlanService.class), mock(UserBehaviorMonitorService.class));
    }

    private SavedTrip trip(Long id, Long userId, boolean isPublic) {
        SavedTrip t = new SavedTrip();
        t.setId(id);
        t.setUserId(userId);
        t.setTitle("Hill country");
        t.setIsPublic(isPublic);
        t.setShareUuid(UUID.randomUUID());
        t.setLastKnownLat(6.8768);
        t.setLastKnownLng(81.0608);
        t.setLastLocationUpdatedAt(Instant.now());
        t.setCurrentStopIndex(2);
        when(trips.findById(id)).thenReturn(Optional.of(t));
        when(trips.findByShareUuid(t.getShareUuid())).thenReturn(Optional.of(t));
        return t;
    }

    @SuppressWarnings("unchecked")
    @Test
    void sharedViewHasNoLocationOrProgress() {
        SavedTrip t = trip(10L, 7L, true);
        Map<String, Object> data = (Map<String, Object>) service.getSharedTrip(t.getShareUuid().toString()).get("data");
        assertEquals("Hill country", data.get("title"));
        for (String field : TripService.PRIVATE_TRIP_FIELDS) {
            assertFalse(data.containsKey(field), field + " must not be in the shared view");
        }
        assertFalse(data.toString().contains("81.0608"));
    }

    @Test
    void unsharedTripIsNotFoundByItsOldLink() {
        SavedTrip t = trip(11L, 7L, true);
        UUID oldLink = t.getShareUuid();

        service.unshareTrip(11L, owner);

        assertFalse(t.getIsPublic());
        assertNotEquals(oldLink, t.getShareUuid());
        when(trips.findByShareUuid(oldLink)).thenReturn(Optional.empty());
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.getSharedTrip(oldLink.toString()));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    void privateTripIsNotServedEvenWithTheRightLink() {
        SavedTrip t = trip(12L, 7L, false);
        assertThrows(ResponseStatusException.class, () -> service.getSharedTrip(t.getShareUuid().toString()));
    }

    @Test
    void onlyTheOwnerOrAnAdminCanShareOrUnshare() {
        trip(13L, 7L, false);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.shareTrip(13L, stranger)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.unshareTrip(13L, stranger)).getStatusCode());
        assertEquals(true, service.shareTrip(13L, owner).get("success"));
        assertEquals(true, service.unshareTrip(13L, admin).get("success"));
    }

    @Test
    void tripWithoutAnOwnerIsNotOpenToEveryone() {
        trip(14L, null, false);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.deleteTrip(14L, stranger)).getStatusCode());
        verify(trips, never()).delete(any());
    }

    @Test
    void missingCallerIsRejected() {
        trip(15L, 7L, false);
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(ResponseStatusException.class,
                () -> service.deleteTrip(15L, null)).getStatusCode());
    }

    @Test
    void resavingDoesNotRepublishAnUnsharedTrip() {
        SavedTrip t = trip(16L, 7L, false);
        try {
            service.saveTrip(new java.util.HashMap<>(Map.of("id", 16, "title", "Renamed")), owner);
        } catch (RuntimeException ignored) {
            // Later steps of saveTrip touch collaborators that are mocks; only the flag matters here.
        }
        verify(trips, atLeastOnce()).save(t); // reached the save that used to force is_public = true
        assertFalse(t.getIsPublic());
    }

    @Test
    void savingSomeoneElsesTripIsForbidden() {
        trip(17L, 7L, true);
        assertThrows(ResponseStatusException.class,
                () -> service.saveTrip(new java.util.HashMap<>(Map.of("id", 17)), stranger));
    }

    @Test
    void newTripsArePrivateEvenIfTheRequestAsksForPublic() {
        try {
            service.saveTrip(new java.util.HashMap<>(Map.of("title", "New", "isPublic", true, "is_public", true)), owner);
        } catch (RuntimeException ignored) {
            // Later steps touch mocked collaborators; only the saved flag matters here.
        }
        org.mockito.ArgumentCaptor<SavedTrip> saved = org.mockito.ArgumentCaptor.forClass(SavedTrip.class);
        verify(trips, atLeastOnce()).save(saved.capture());
        assertFalse(saved.getValue().getIsPublic());
    }
}
