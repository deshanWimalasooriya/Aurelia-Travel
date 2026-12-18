package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.MlFeedbackLog;
import com.aureliatravel.backend.entity.SavedTrip;
import com.aureliatravel.backend.repository.MlFeedbackLogRepository;
import com.aureliatravel.backend.repository.SavedTripRepository;
import com.aureliatravel.backend.repository.TripItemRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** NS-19: ML training feedback cannot be written anonymously or with arbitrary values. */
class MlFeedbackSecurityTest {

    private SavedTripRepository trips;
    private MlFeedbackLogRepository feedback;
    private TripService service;
    private final AuthUserPrincipal user = new AuthUserPrincipal(7L, "u@example.com", "USER", "U", "U");

    @BeforeEach
    void setUp() {
        trips = mock(SavedTripRepository.class);
        feedback = mock(MlFeedbackLogRepository.class);
        service = new TripService(trips, mock(TripItemRepository.class), feedback,
                mock(SmartPlanService.class), mock(UserBehaviorMonitorService.class));
    }

    private MlFeedbackLog saved() {
        ArgumentCaptor<MlFeedbackLog> captor = ArgumentCaptor.forClass(MlFeedbackLog.class);
        verify(feedback).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void anonymousFeedbackIsRejected() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.recordFeedback(new HashMap<>(Map.of("actionType", "CONFIRMED")), null));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        verify(feedback, never()).save(any());
    }

    @Test
    void rewardIsClampedToMinusOneToOne() {
        service.recordFeedback(new HashMap<>(Map.of("actionType", "CONFIRMED", "rewardSignal", 1000)), user);
        assertEquals(0, saved().getRewardSignal().compareTo(BigDecimal.ONE));

        reset(feedback);
        service.recordFeedback(new HashMap<>(Map.of("actionType", "DELETED", "rewardSignal", "-50")), user);
        assertEquals(0, saved().getRewardSignal().compareTo(BigDecimal.ONE.negate()));
    }

    @Test
    void unknownActionsAndItemTypesAreRejected() {
        assertThrows(ResponseStatusException.class,
                () -> service.recordFeedback(new HashMap<>(Map.of("actionType", "BOOST_MY_HOTEL")), user));
        assertThrows(ResponseStatusException.class,
                () -> service.recordFeedback(new HashMap<>(Map.of("itemType", "ANYTHING")), user));
        verify(feedback, never()).save(any());
    }

    @Test
    void feedbackIsOnlyAttachedToTheCallersOwnTrip() {
        SavedTrip someoneElses = new SavedTrip();
        someoneElses.setId(40L);
        someoneElses.setUserId(99L);
        when(trips.findById(40L)).thenReturn(Optional.of(someoneElses));

        service.recordFeedback(new HashMap<>(Map.of("tripId", 40)), user);

        MlFeedbackLog log = saved();
        assertNull(log.getTripId());
        assertEquals(7L, log.getUserId());
    }
}
