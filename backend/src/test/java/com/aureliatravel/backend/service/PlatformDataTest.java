package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Admin figures, platform settings and wishlists work on real, checked data. */
class PlatformDataTest {

    private final BookingRepository bookings = mock(BookingRepository.class);
    private final HotelRepository hotels = mock(HotelRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final WishlistRepository wishlists = mock(WishlistRepository.class);
    private final PlatformSettingRepository settings = mock(PlatformSettingRepository.class);
    private final PlatformStatsService stats = new PlatformStatsService(bookings, hotels, users);
    private final AuthUserPrincipal traveller = new AuthUserPrincipal(7L, "t@example.com", "USER", "T", "T");
    private GovernanceService governance;

    @BeforeEach
    void setUp() {
        governance = new GovernanceService(
                mock(ReviewRepository.class), wishlists, mock(NotificationRepository.class),
                mock(CommissionPaymentRepository.class), settings,
                mock(ComplaintSuggestionRepository.class), mock(ContactMessageRepository.class),
                mock(ChatMessageRepository.class), mock(ActivityLogRepository.class), users, hotels, bookings);
        when(settings.findAll()).thenReturn(List.of(new PlatformSetting()));
        when(settings.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Booking booking(String status, String total, String createdAt) {
        Booking b = mock(Booking.class);
        when(b.getStatus()).thenReturn(status);
        when(b.getTotalPrice()).thenReturn(new BigDecimal(total));
        when(b.getCommission()).thenReturn(new BigDecimal(total).movePointLeft(1));
        when(b.getCreatedAt()).thenReturn(Instant.parse(createdAt));
        return b;
    }

    private static Hotel hotel(long id, String status) {
        Hotel h = new Hotel();
        h.setId(id);
        h.setStatus(status);
        h.setIsActive(true);
        return h;
    }

    @Test
    void chartAndTotalsCountOnlyRealEarningBookings() {
        List<Booking> all = List.of(
                booking("confirmed", "100", "2026-12-05T00:00:00Z"),
                booking("completed", "50", "2026-10-10T00:00:00Z"),
                booking("confirmed", "7", "2026-11-30T20:00:00Z"), // Already December in Sri Lanka.
                booking("confirmed", "1000", "2026-01-01T00:00:00Z"), // Too old for the chart.
                booking("cancelled", "900", "2026-12-05T00:00:00Z"),
                booking("expired", "900", "2026-12-05T00:00:00Z"),
                booking("pending", "900", "2026-12-05T00:00:00Z"));
        when(bookings.findAll()).thenReturn(all);

        Map<String, Object> result = stats.analytics(Instant.parse("2026-12-19T00:00:00Z"));
        List<?> chart = (List<?>) result.get("revenue");
        assertEquals(List.of("Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
                chart.stream().map(m -> ((Map<?, ?>) m).get("name")).toList());
        assertEquals(List.of("0", "0", "0", "50", "0", "107"),
                chart.stream().map(m -> ((Map<?, ?>) m).get("value").toString()).toList());

        Map<?, ?> totals = (Map<?, ?>) stats.stats().get("data");
        assertEquals(4, totals.get("totalBookings"));
        assertEquals(new BigDecimal("1157"), totals.get("totalRevenue"));
    }

    @Test
    void settingsKeepSocialLinksAndLeaveMissingFieldsAlone() {
        PlatformSetting saved = governance.updatePlatformSettings(Map.of(
                "facebook_url", "facebook.com/aurelia", "commission_rate", "12.5"));
        assertEquals("https://facebook.com/aurelia", saved.getFacebookUrl());
        assertEquals(new BigDecimal("12.50"), saved.getCommissionRate());
        assertEquals("support@aureliatravel.lk", saved.getSupportEmail());
    }

    @ParameterizedTest
    @CsvSource({"commission_rate, -1", "commission_rate, 101", "commission_rate, abc", "support_email, ''",
            "support_email, nope", "contact_phone, <b>", "facebook_url, javascript:alert(1)", "twitter_url, 'https://x.com@evil.example'"})
    void badSettingsAreRejected(String field, String value) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> governance.updatePlatformSettings(Map.of(field, value)));
        assertEquals(400, ex.getStatusCode().value());
        verify(settings, never()).save(any());
    }

    @Test
    void onlyPublicHotelsCanBeSaved() {
        when(hotels.findById(1L)).thenReturn(Optional.of(hotel(1, "approved")));
        when(hotels.findById(2L)).thenReturn(Optional.of(hotel(2, "pending")));
        assertEquals(true, governance.toggleWishlist(1L, traveller).get("saved"));
        assertThrows(ResponseStatusException.class, () -> governance.toggleWishlist(2L, traveller));
        assertThrows(ResponseStatusException.class, () -> governance.toggleWishlist(3L, traveller));
        verify(wishlists, times(1)).save(any());
    }

    @Test
    void clearingRemovesOnlyTheCallersList() {
        governance.clearWishlist(traveller);
        verify(wishlists).deleteByUserId(7L);
        verifyNoMoreInteractions(wishlists);
    }
}
