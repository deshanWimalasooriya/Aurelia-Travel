package com.aureliatravel.backend;

import com.aureliatravel.backend.config.GlobalExceptionHandler;
import com.aureliatravel.backend.controller.HotelController;
import com.aureliatravel.backend.controller.RoomController;
import com.aureliatravel.backend.entity.Amenity;
import com.aureliatravel.backend.entity.Hotel;
import com.aureliatravel.backend.entity.HotelImage;
import com.aureliatravel.backend.entity.Room;
import com.aureliatravel.backend.entity.RoomAvailability;
import com.aureliatravel.backend.repository.AmenityRepository;
import com.aureliatravel.backend.repository.HotelImageRepository;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.RoomAvailabilityRepository;
import com.aureliatravel.backend.repository.RoomRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.HotelService;
import com.aureliatravel.backend.service.SupabaseStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Isolated unit & MockMvc tests for Hotel Creation & Management.
 * Uses Mockito mocks exclusively — zero database or network calls.
 */
@ExtendWith(MockitoExtension.class)
class HotelCreationAndManagementTest {

    @Mock private HotelRepository hotelRepository;
    @Mock private HotelImageRepository hotelImageRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private RoomAvailabilityRepository availabilityRepository;
    @Mock private AmenityRepository amenityRepository;

    private HotelService hotelService;
    private MockMvc hotelMockMvc;

    private final AuthUserPrincipal managerA =
            new AuthUserPrincipal(10L, "managerA@aurelia.lk", "HOTEL_MANAGER", "Manager", "A");
    private final AuthUserPrincipal managerB =
            new AuthUserPrincipal(20L, "managerB@aurelia.lk", "HOTEL_MANAGER", "Manager", "B");
    private final AuthUserPrincipal admin =
            new AuthUserPrincipal(1L, "admin@aurelia.lk", "ADMIN", "Super", "Admin");

    @BeforeEach
    void setUp() {
        hotelService = new HotelService(
                hotelRepository, hotelImageRepository, roomRepository, availabilityRepository, amenityRepository
        );
        HotelController hotelController = new HotelController(hotelService);
        hotelMockMvc = MockMvcBuilders.standaloneSetup(hotelController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(AuthUserPrincipal principal) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @Test
    void createHotel_persistsHotelAndPrimaryImageOrder() {
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> {
            Hotel h = inv.getArgument(0);
            h.setId(101L);
            return h;
        });
        when(roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(101L)).thenReturn(List.of());
        when(hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(101L)).thenReturn(List.of());
        when(amenityRepository.findNamesByHotelId(101L)).thenReturn(List.of());

        Map<String, Object> req = Map.of(
                "name", "Ella Peak Sanctuary",
                "city", "Ella",
                "address", "Nine Arch Road",
                "star_rating", 5,
                "latitude", "6.8667",
                "longitude", "81.0466",
                "images", List.of(
                        Map.of("url", "https://res.cloudinary.com/aurelia/image/upload/main.jpg"),
                        Map.of("url", "https://res.cloudinary.com/aurelia/image/upload/pool.jpg")
                )
        );

        Map<String, Object> result = hotelService.createHotel(req, managerA);

        assertEquals(true, result.get("success"));
        assertEquals(101L, result.get("id"));

        ArgumentCaptor<HotelImage> imgCaptor = ArgumentCaptor.forClass(HotelImage.class);
        verify(hotelImageRepository, times(2)).save(imgCaptor.capture());
        List<HotelImage> savedImages = imgCaptor.getAllValues();
        assertTrue(savedImages.get(0).getIsPrimary());
        assertEquals(0, savedImages.get(0).getDisplayOrder());
        assertFalse(savedImages.get(1).getIsPrimary());
        assertEquals(1, savedImages.get(1).getDisplayOrder());
    }

    @Test
    void createRoom_seeds60DaysOfAvailability() {
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> {
            Room r = inv.getArgument(0);
            r.setId(55L);
            return r;
        });

        Hotel owned = new Hotel();
        owned.setId(101L);
        owned.setManagerId(managerA.getId());
        when(hotelRepository.findById(101L)).thenReturn(Optional.of(owned));

        Room created = hotelService.createRoom(101L, Map.of(
                "name", "Tea Mist Suite",
                "room_type", "Suite",
                "price_per_night", "185.00",
                "max_guests", 3,
                "total_quantity", 4
        ), managerA);

        assertEquals("Tea Mist Suite", created.getName());
        assertEquals(new BigDecimal("185.00"), created.getPricePerNight());
        assertEquals(4, created.getTotalQuantity());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<RoomAvailability>> calCaptor = ArgumentCaptor.forClass(List.class);
        verify(availabilityRepository).saveAll(calCaptor.capture());
        assertEquals(60, calCaptor.getValue().size());
        assertTrue(calCaptor.getValue().stream().allMatch(slot -> slot.getAvailableQuantity() == 4));
    }

    @Test
    void updateHotel_blocksNonOwnerManagerWith403() {
        Hotel existing = new Hotel();
        existing.setId(101L);
        existing.setManagerId(managerB.getId());
        when(hotelRepository.findById(101L)).thenReturn(Optional.of(existing));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                hotelService.updateHotel(101L, Map.of("name", "Hijacked Name"), managerA));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    void updateHotel_allowsAdminOverride() {
        Hotel existing = new Hotel();
        existing.setId(101L);
        existing.setManagerId(managerB.getId());
        existing.setName("Old Name");
        existing.setCity("Galle");
        when(hotelRepository.findById(101L)).thenReturn(Optional.of(existing));
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(101L)).thenReturn(List.of());
        when(hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(101L)).thenReturn(List.of());
        when(amenityRepository.findNamesByHotelId(101L)).thenReturn(List.of());

        Map<String, Object> res = hotelService.updateHotel(101L, Map.of("name", "Verified Galle Villa"), admin);
        assertEquals(true, res.get("success"));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.get("data");
        assertEquals("Verified Galle Villa", data.get("name"));
    }

    @Test
    void searchHotels_filtersByMinAndMaxPriceRange() {
        Hotel budget = new Hotel();
        budget.setId(1L);
        budget.setName("Galle Cozy Inn");
        budget.setCity("Galle");

        Hotel luxury = new Hotel();
        luxury.setId(2L);
        luxury.setName("Aman Galle Fort");
        luxury.setCity("Galle");

        Room cheapRoom = new Room();
        cheapRoom.setHotelId(1L);
        cheapRoom.setPricePerNight(new BigDecimal("95.00"));

        Room expensiveRoom = new Room();
        expensiveRoom.setHotelId(2L);
        expensiveRoom.setPricePerNight(new BigDecimal("450.00"));

        when(hotelRepository.searchApproved("Galle", null)).thenReturn(List.of(budget, luxury));
        when(roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(1L)).thenReturn(List.of(cheapRoom));
        when(roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(2L)).thenReturn(List.of(expensiveRoom));
        when(hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(any())).thenReturn(List.of());
        when(amenityRepository.findNamesByHotelId(any())).thenReturn(List.of());

        List<Map<String, Object>> filtered = hotelService.searchHotels(
                "Galle", null, new BigDecimal("50"), new BigDecimal("150"));
        assertEquals(1, filtered.size());
        assertEquals("Galle Cozy Inn", filtered.get(0).get("name"));
    }

    @Test
    void getHotelMockMvc_returns404WhenMissing() throws Exception {
        when(hotelRepository.findById(999L)).thenReturn(Optional.empty());

        hotelMockMvc.perform(get("/api/hotels/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void createHotelMockMvc_executesWithManagerPrincipal() throws Exception {
        authenticateAs(managerA);
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> {
            Hotel h = inv.getArgument(0);
            h.setId(77L);
            return h;
        });
        when(roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(77L)).thenReturn(List.of());
        when(hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(77L)).thenReturn(List.of());
        when(amenityRepository.findNamesByHotelId(77L)).thenReturn(List.of());

        hotelMockMvc.perform(post("/api/hotels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kandy Ridge\",\"city\":\"Kandy\",\"latitude\":7.29,\"longitude\":80.63}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.id").value(77));
    }

    // -------------------------------------------------------------------------
    // INTENTIONAL AUDIT BUG EXPOSURE TESTS (Documented in HOTEL_BOOKING_AUDIT_REPORT.md)
    // These tests assert the REQUIRED secure/correct production behavior and
    // intentionally fail against the unmodified codebase until fixes are applied.
    // -------------------------------------------------------------------------

    @Test
    void auditBugExposure_HIGH04_partnerCreatedHotelMustRequirePendingApproval() {
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> {
            Hotel h = inv.getArgument(0);
            h.setId(200L);
            return h;
        });
        when(roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(200L)).thenReturn(List.of());
        when(hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(200L)).thenReturn(List.of());
        when(amenityRepository.findNamesByHotelId(200L)).thenReturn(List.of());

        Map<String, Object> res = hotelService.createHotel(
                Map.of("name", "Unmoderated Villa", "city", "Mirissa", "latitude", "5.94", "longitude", "80.45"),
                managerA
        );
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.get("data");

        assertEquals("pending", data.get("status"),
                "AUDIT BUG HIGH-04: Partner-created hotels currently auto-approve immediately without moderation.");
    }

    @Test
    void auditBugExposure_CRIT03_deleteHotelMustEnforceOwnerOrAdminCheck() throws Exception {
        Hotel partnerBHotel = new Hotel();
        partnerBHotel.setId(303L);
        partnerBHotel.setManagerId(managerB.getId());
        lenient().when(hotelRepository.findById(303L)).thenReturn(Optional.of(partnerBHotel));

        authenticateAs(managerA);
        hotelMockMvc.perform(delete("/api/hotels/303"))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditBugExposure_MED01_updateHotelMustPersistIsActiveToggle() {
        Hotel hotel = new Hotel();
        hotel.setId(404L);
        hotel.setManagerId(admin.getId());
        hotel.setIsActive(true);
        hotel.setCity("Colombo");
        when(hotelRepository.findById(404L)).thenReturn(Optional.of(hotel));
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> inv.getArgument(0));
        when(roomRepository.findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(404L)).thenReturn(List.of());
        when(hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(404L)).thenReturn(List.of());
        when(amenityRepository.findNamesByHotelId(404L)).thenReturn(List.of());

        Map<String, Object> res = hotelService.updateHotel(404L, Map.of("is_active", false), admin);
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.get("data");

        assertEquals(false, data.get("is_active"),
                "AUDIT BUG MED-01: HotelService.applyHotelFields ignores is_active updates from SuperHotels/DashboardHotels.");
    }

    @Test
    void createHotelRejectsImageUrlsOutsideTheAllowList() {
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> {
            Hotel h = inv.getArgument(0);
            h.setId(102L);
            return h;
        });
        Map<String, Object> req = Map.of(
                "name", "Tracker Inn",
                "city", "Ella",
                "images", List.of(Map.of("url", "javascript:alert(document.cookie)"))
        );
        // NS-28: stored image URLs must be https on an approved host.
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> hotelService.createHotel(req, managerA));
        verify(hotelImageRepository, never()).save(any(HotelImage.class));
    }

    private Hotel storedHotel(String... imageUrls) {
        Hotel hotel = new Hotel();
        hotel.setId(101L);
        hotel.setManagerId(10L);
        hotel.setName("Hill House");
        hotel.setCity("Kandy");
        lenient().when(hotelRepository.findById(101L)).thenReturn(Optional.of(hotel));
        lenient().when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(hotelImageRepository.findByHotelIdOrderByDisplayOrderAsc(101L))
                .thenReturn(java.util.Arrays.stream(imageUrls).map(url -> {
                    HotelImage img = new HotelImage();
                    img.setHotelId(101L);
                    img.setImageUrl(url);
                    return img;
                }).toList());
        return hotel;
    }

    @Test
    void updateHotelReplacesPhotosCoverFirstAndKeepsOldOnes() {
        String old = "https://old-host.example/a.jpg";
        String cover = "https://images.unsplash.com/new.jpg";
        Hotel hotel = storedHotel(old);
        hotelService.updateHotel(101L, Map.of(
                "address_line_1", "1 Lake Road", "state", "Central",
                "images", List.of(Map.of("url", old, "isPrimary", false), Map.of("url", cover, "isPrimary", true))
        ), managerA);

        ArgumentCaptor<HotelImage> saved = ArgumentCaptor.forClass(HotelImage.class);
        verify(hotelImageRepository).deleteByHotelId(101L);
        verify(hotelImageRepository, times(2)).save(saved.capture());
        assertEquals(List.of(cover, old), saved.getAllValues().stream().map(HotelImage::getImageUrl).toList());
        assertTrue(saved.getAllValues().get(0).getIsPrimary());
        assertEquals("1 Lake Road", hotel.getAddress());
        assertEquals("Central", hotel.getProvince());
    }

    @Test
    void updateHotelRejectsNewPhotosFromUnknownHostsAndKeepsTheOldList() {
        storedHotel("https://images.unsplash.com/a.jpg");
        assertThrows(ResponseStatusException.class, () -> hotelService.updateHotel(101L,
                Map.of("images", List.of(Map.of("url", "https://tracker.example/x.gif"))), managerA));
        verify(hotelImageRepository, never()).deleteByHotelId(any());
    }

    @Test
    void publishToggleLeavesPhotosAlone() {
        storedHotel("https://images.unsplash.com/a.jpg");
        hotelService.updateHotel(101L, Map.of("is_active", false), managerA);
        verify(hotelImageRepository, never()).deleteByHotelId(any());
        verify(hotelImageRepository, never()).save(any());
    }

    @Test
    void auditBugExposure_HIGH01_uploadMustRejectSvgScriptFiles() {
        SupabaseStorageService storageService =
                new SupabaseStorageService(RestClient.builder().build(), "", "", "aurelia-media");
        MockMultipartFile maliciousSvg = new MockMultipartFile(
                "file", "xss.svg", "image/svg+xml", "<svg onload='alert(1)'></svg>".getBytes()
        );

        // Rejections are ResponseStatusException (400) so the reason reaches the user (NS-15/NS-23).
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () ->
                        storageService.uploadMedia(maliciousSvg, "hotels",
                                new com.aureliatravel.backend.security.AuthUserPrincipal(5L, "m@x.test", "HOTEL_MANAGER", "M", "M")),
                "AUDIT BUG HIGH-01: SupabaseStorageService accepts unvalidated SVG/script uploads without MIME allowlist.");
    }
}
