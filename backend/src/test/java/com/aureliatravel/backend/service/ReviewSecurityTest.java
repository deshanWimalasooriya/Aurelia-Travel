package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.Booking;
import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.Notification;
import com.aureliatravel.backend.entity.Review;
import com.aureliatravel.backend.entity.User;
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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** NS-20: reviews need a finished stay, one per stay, rating 1-5; list endpoints are scoped. */
class ReviewSecurityTest {

    private ReviewRepository reviews;
    private BookingRepository bookings;
    private HotelRepository hotels;
    private UserRepository users;
    private NotificationRepository notifications;
    private GovernanceService service;
    private final AuthUserPrincipal guest = new AuthUserPrincipal(7L, "g@example.com", "USER", "G", "G");
    private final AuthUserPrincipal manager = new AuthUserPrincipal(50L, "m@example.com", "HOTEL_MANAGER", "M", "M");

    @BeforeEach
    void setUp() {
        reviews = mock(ReviewRepository.class);
        bookings = mock(BookingRepository.class);
        hotels = mock(HotelRepository.class);
        users = mock(UserRepository.class);
        notifications = mock(NotificationRepository.class);
        when(reviews.save(any(Review.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new GovernanceService(reviews, mock(WishlistRepository.class), notifications,
                mock(CommissionPaymentRepository.class), mock(PlatformSettingRepository.class),
                mock(ComplaintSuggestionRepository.class), mock(ContactMessageRepository.class),
                mock(ChatMessageRepository.class), mock(ActivityLogRepository.class), users,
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

    /** A review by guest 7 of hotel 3, which manager 50 runs. */
    private Review storedReview() {
        Hotel hotel = new Hotel();
        hotel.setId(3L);
        hotel.setManagerId(50L);
        hotel.setName("Tea House");
        User author = new User();
        author.setId(7L);
        author.setFirstName("Nimal");
        author.setLastName("Perera");
        author.setEmail("nimal@guest.example");
        Review review = new Review();
        review.setHotelId(3L);
        review.setUserId(7L);
        review.setBookingId(5L);
        review.setRating(4);
        when(reviews.findById(1L)).thenReturn(Optional.of(review));
        when(hotels.findById(3L)).thenReturn(Optional.of(hotel));
        when(hotels.findAllById(any())).thenReturn(List.of(hotel));
        when(users.findAllById(any())).thenReturn(List.of(author));
        return review;
    }

    @Test
    void managerRepliesThenEditsAndTheGuestIsToldOnce() {
        Review review = storedReview();

        Map<String, Object> first = service.replyToReview(1L, "  Thank you!  ", manager);
        service.replyToReview(1L, "Thank you, come again", manager);

        assertEquals("Thank you!", first.get("hotel_response"));
        assertEquals("Thank you, come again", review.getManagerReply());
        org.mockito.ArgumentCaptor<Notification> sent = org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(notifications, times(1)).save(sent.capture());
        assertEquals(7L, sent.getValue().getUserId());
    }

    @Test
    void onlyTheHotelsManagerOrAnAdminCanReply() {
        Review review = storedReview();
        AuthUserPrincipal otherManager = new AuthUserPrincipal(51L, "o@example.com", "HOTEL_MANAGER", "O", "O");
        for (AuthUserPrincipal caller : new AuthUserPrincipal[]{otherManager, guest, null}) {
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.replyToReview(1L, "Hijacked", caller));
            assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        }
        assertNull(review.getManagerReply());

        service.replyToReview(1L, "From support", new AuthUserPrincipal(1L, "a@example.com", "ADMIN", "A", "A"));
        assertEquals("From support", review.getManagerReply());
    }

    @Test
    void emptyOverlongAndMissingRepliesAreRejected() {
        storedReview();
        for (Object bad : new Object[]{null, "  ", "x".repeat(GovernanceService.MAX_REVIEW_LENGTH + 1)}) {
            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                    () -> service.replyToReview(1L, bad, manager)).getStatusCode());
        }
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.replyToReview(99L, "Hello", manager)).getStatusCode());
        verify(reviews, never()).save(any());
    }

    @Test
    void publicReviewsHideIdsAndShortenNames() {
        Review review = storedReview();
        when(reviews.findByHotelIdOrderByCreatedAtDesc(3L)).thenReturn(List.of(review));
        when(reviews.findTop12ByOrderByCreatedAtDesc()).thenReturn(List.of(review));

        Map<String, Object> shown = service.getHotelReviews(3L).get(0);

        assertEquals("Nimal P.", shown.get("user_name"));
        assertEquals("Tea House", shown.get("hotel_name"));
        assertFalse(shown.containsKey("user_id"));
        assertFalse(shown.containsKey("booking_id"));
        assertFalse(shown.toString().contains("nimal@guest.example"));
        assertEquals("Nimal Perera", service.getReviewsForModeration().get(0).get("guest_name"));
    }

    @Test
    void titleIsStoredAndLimited() {
        when(bookings.findByUserIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(
                booking(5, 3, "completed", LocalDate.now().minusDays(1))));
        Map<String, Object> m = body(3, 5);
        m.put("title", " Great views ");
        assertEquals("Great views", service.addReview(m, guest).getTitle());
        m.put("title", "x".repeat(GovernanceService.MAX_REVIEW_TITLE_LENGTH + 1));
        assertThrows(ResponseStatusException.class, () -> service.addReview(m, guest));
    }
}
