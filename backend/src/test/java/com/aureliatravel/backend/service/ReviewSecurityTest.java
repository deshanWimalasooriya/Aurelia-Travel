package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.Booking;
import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.Review;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** NS-20: reviews need a finished stay, one per stay, rating 1-5; list endpoints are scoped. */
class ReviewSecurityTest {

    private ReviewRepository reviews;
    private BookingRepository bookings;
    private HotelRepository hotels;
    private GovernanceService service;
    private final AuthUserPrincipal guest = new AuthUserPrincipal(7L, "g@example.com", "USER", "G", "G");
    private final AuthUserPrincipal manager = new AuthUserPrincipal(50L, "m@example.com", "HOTEL_MANAGER", "M", "M");

    @BeforeEach
    void setUp() {
        reviews = mock(ReviewRepository.class);
        bookings = mock(BookingRepository.class);
        hotels = mock(HotelRepository.class);
        when(reviews.save(any(Review.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new GovernanceService(reviews, mock(WishlistRepository.class), mock(NotificationRepository.class),
                mock(CommissionPaymentRepository.class), mock(PlatformSettingRepository.class),
                mock(ComplaintSuggestionRepository.class), mock(ContactMessageRepository.class),
                mock(ChatMessageRepository.class), mock(ActivityLogRepository.class), mock(UserRepository.class),
                hotels, bookings);
    }

    private Booking booking(long id, long hotelId, String status, LocalDate checkOut) {
        Booking b = new Booking();
        b.setId(id);
        b.setUserId(7L);
        b.setHotelId(hotelId);
        b.setStatus(status);
        b.setCheckOut(checkOut);
        return b;
    }

    private Map<String, Object> body(Object hotelId, Object rating) {
        Map<String, Object> m = new HashMap<>();
        m.put("hotel_id", hotelId);
        m.put("rating", rating);
        m.put("comment", "Lovely stay");
        return m;
    }

    @Test
    void reviewWithoutAStayIsForbidden() {
        when(bookings.findByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of());
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.addReview(body(3, 5), guest));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verify(reviews, never()).save(any());
    }

    @Test
    void pendingCancelledOrFutureStaysDoNotCount() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        when(bookings.findByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                booking(1, 3, "pending", LocalDate.now().minusDays(3)),
                booking(2, 3, "cancelled", LocalDate.now().minusDays(3)),
                booking(3, 3, "confirmed", tomorrow),
                booking(4, 9, "completed", LocalDate.now().minusDays(3)))); // other hotel
        assertThrows(ResponseStatusException.class, () -> service.addReview(body(3, 5), guest));
    }

    @Test
    void finishedStayIsLinkedToTheReview() {
        when(bookings.findByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                booking(5, 3, "confirmed", LocalDate.now().minusDays(1))));
        Review saved = service.addReview(body("3", "4"), guest);
        assertEquals(5L, saved.getBookingId());
        assertEquals(4, saved.getRating());
        assertEquals(7L, saved.getUserId());
    }

    @Test
    void requestedBookingMustBeTheCallersFinishedStay() {
        when(bookings.findByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                booking(8, 3, "completed", LocalDate.now().minusDays(4)),
                booking(9, 3, "pending", LocalDate.now().minusDays(1))));
        Map<String, Object> other = body(3, 5);
        other.put("booking_id", 77); // not one of the caller's bookings
        assertThrows(ResponseStatusException.class, () -> service.addReview(other, guest));
        Map<String, Object> unfinished = body(3, 5);
        unfinished.put("booking_id", 9);
        assertThrows(ResponseStatusException.class, () -> service.addReview(unfinished, guest));
        Map<String, Object> ok = body(3, 5);
        ok.put("booking_id", 8);
        assertEquals(8L, service.addReview(ok, guest).getBookingId());
    }

    @Test
    void eachStayCanBeReviewedOnce() {
        when(bookings.findByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                booking(6, 3, "completed", LocalDate.now().minusDays(10))));
        when(reviews.existsByBookingId(6L)).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> service.addReview(body(3, 5), guest));
    }

    @Test
    void ratingMustBeOneToFive() {
        when(bookings.findByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                booking(7, 3, "completed", LocalDate.now().minusDays(2))));
        for (Object bad : new Object[]{1000, -5, 0, 6, "abc", "4.5"}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.addReview(body(3, bad), guest), String.valueOf(bad));
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        }
        verify(reviews, never()).save(any());
    }

    @Test
    void overlongCommentIsRejected() {
        Map<String, Object> m = body(3, 5);
        m.put("comment", "x".repeat(GovernanceService.MAX_REVIEW_LENGTH + 1));
        assertThrows(ResponseStatusException.class, () -> service.addReview(m, guest));
    }

    @Test
    void myReviewsAndManagerReviewsAreScoped() {
        service.getMyReviews(guest);
        verify(reviews).findByUserIdOrderByCreatedAtDesc(7L);

        Hotel own = new Hotel();
        own.setId(3L);
        when(hotels.findByManagerIdOrderByCreatedAtDesc(50L)).thenReturn(List.of(own));
        service.getManagerReviews(manager);
        verify(reviews).findByHotelIdInOrderByCreatedAtDesc(List.of(3L));
        verify(reviews, never()).findTop12ByOrderByCreatedAtDesc();
    }
}
