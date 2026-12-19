package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.Amenity;
import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Contact details, policies and amenities: what managers type is kept, and checked first. */
class HotelDetailsFieldsTest {

    private final HotelRepository hotels = mock(HotelRepository.class);
    private final AmenityRepository amenities = mock(AmenityRepository.class);
    private final AuthUserPrincipal manager = new AuthUserPrincipal(10L, "m@test.example", "HOTEL_MANAGER", "M", "A");
    private final AuthUserPrincipal otherManager = new AuthUserPrincipal(20L, "o@test.example", "HOTEL_MANAGER", "O", "B");
    private HotelService service;
    private Hotel hotel;

    @BeforeEach
    void setUp() {
        service = new HotelService(hotels, mock(HotelImageRepository.class), mock(RoomRepository.class),
                mock(RoomAvailabilityRepository.class), amenities);
        hotel = new Hotel();
        hotel.setId(5L);
        hotel.setManagerId(10L);
        hotel.setName("Tea House");
        hotel.setCity("Ella");
        when(hotels.findById(5L)).thenReturn(Optional.of(hotel));
        when(hotels.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(amenities.findAll()).thenReturn(List.of(amenity(1L, "Free Wi-Fi"), amenity(2L, "Infinity Pool")));
    }

    private static Amenity amenity(Long id, String name) {
        Amenity a = new Amenity();
        a.setId(id);
        a.setName(name);
        return a;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> update(Map<String, Object> req) {
        return (Map<String, Object>) service.updateHotel(5L, req, manager).get("data");
    }

    @Test
    void contactPoliciesAndListsComeBackAsSaved() {
        Map<String, Object> req = new HashMap<>(Map.of(
                "email", "stay@teahouse.example", "phone", "+94 57 222 8888", "website", "teahouse.example",
                "postal_code", "90090", "check_in_time", "15:30", "check_out_time", "10:00",
                "cancellation_policy_hours", 0, "min_age", 21, "damage_deposit", 49.995));
        req.putAll(Map.of("pets_allowed", true, "smoking_allowed", true, "parties_allowed", false,
                "services", List.of("Laundry", "Laundry", " "), "languages", List.of("English", "Hindi"),
                "accepted_payments", List.of("Cash on Arrival"), "custom_rules", "Quiet after 10 PM\n\nNo shoes inside"));

        Map<String, Object> saved = update(req);

        assertEquals("stay@teahouse.example", saved.get("email"));
        assertEquals("https://teahouse.example", saved.get("website"));
        assertEquals("90090", saved.get("postal_code"));
        assertEquals("15:30", saved.get("check_in_time"));
        assertEquals(0, saved.get("cancellation_policy_hours"));
        assertEquals(21, saved.get("min_age"));
        assertEquals("50.00", saved.get("damage_deposit").toString());
        assertEquals(true, saved.get("pets_allowed"));
        assertEquals(List.of("Laundry"), saved.get("services"));
        assertEquals(List.of("English", "Hindi"), saved.get("languages"));
        assertEquals("Quiet after 10 PM\nNo shoes inside", saved.get("custom_rules"));
    }

    @Test
    void publishToggleLeavesEverythingElseAlone() {
        hotel.setEmail("stay@teahouse.example");
        hotel.setCustomAmenities(List.of("Tea tasting"));

        Map<String, Object> saved = update(Map.of("is_active", false));

        assertEquals("stay@teahouse.example", saved.get("email"));
        assertEquals(List.of("Tea tasting"), saved.get("amenities"));
        verify(amenities, never()).unlinkAll(any());
    }

    @Test
    void blankContactDetailsAreCleared() {
        hotel.setPhone("+94 57 222 8888");
        assertNull(update(Map.of("phone", " ")).get("phone"));
    }

    @Test
    void sharedAmenitiesAreLinkedAndTypedOnesStayWithTheHotel() {
        update(Map.of("amenities", List.of(1, "infinity pool", "Tea tasting", "tea TASTING")));

        verify(amenities).unlinkAll(5L);
        verify(amenities).link(5L, 1L);
        verify(amenities).link(5L, 2L);
        assertEquals(List.of("Tea tasting"), hotel.getCustomAmenities());
        verify(amenities, never()).save(any());
    }

    @Test
    void unknownAmenityIdIsRejected() {
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> update(Map.of("amenities", List.of(999)))).getStatusCode().value());
    }

    @ParameterizedTest
    @CsvSource({
            "website, javascript:alert(1)", "website, javascript://x.example/%0aalert(1)", "website, data://text.html",
            "website, https://bank.example@evil.example", "website, ftp://files.example",
            "email, not-an-email", "phone, call me", "check_in_time, 25:00", "check_out_time, noon",
            "cancellation_policy_hours, -1", "min_age, 5", "damage_deposit, -10", "damage_deposit, 1e-900000000",
            "star_rating, 9"
    })
    void badValuesAreRejected(String field, String value) {
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> update(Map.of(field, value))).getStatusCode().value());
        verify(hotels, never()).save(any());
    }

    @Test
    void anotherManagerCannotChangeThem() {
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> service.updateHotel(5L, Map.of("email", "x@evil.example", "amenities", List.of(1)), otherManager))
                .getStatusCode().value());
        verify(amenities, never()).unlinkAll(any());
    }

    @Test
    void searchResultsLeaveOutContactDetails() {
        hotel.setEmail("stay@teahouse.example");
        assertFalse(service.toHotelSummary(hotel).containsKey("email"));
        assertFalse(service.toHotelSummary(hotel).containsKey("phone"));
        assertEquals("stay@teahouse.example", service.getHotelDetails(5L, null).get("email"));
    }

    @Test
    void descriptionKeepsFormattingAndDropsScripts() {
        update(Map.of("description", "<b>Cosy</b><div>Line two</div><img src=x onerror=alert(1)><script>alert(1)</script>"));
        assertEquals("<b>Cosy</b><div>Line two</div>", hotel.getDescription());
        assertEquals("Cosy Line two", HotelService.plainText(hotel.getDescription()));

        update(Map.of("description", "First line\nSecond line"));
        assertEquals("First line\nSecond line", hotel.getDescription());
    }
}
