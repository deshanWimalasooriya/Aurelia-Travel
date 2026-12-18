package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.HotelService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/hotels")
public class HotelController {

    private final HotelService hotelService;

    public HotelController(HotelService hotelService) {
        this.hotelService = hotelService;
    }

    @GetMapping({"", "/search"})
    public Map<String, Object> searchHotels(
            @RequestParam(required = false) String city,
            @RequestParam(required = false, name = "propertyType") String propertyType,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice
    ) {
        List<Map<String, Object>> hotels = hotelService.searchHotels(city, propertyType, minPrice, maxPrice);
        return Map.of("success", true, "data", hotels, "count", hotels.size());
    }

    @GetMapping("/top-rated")
    public Map<String, Object> topRatedHotels() {
        List<Map<String, Object>> hotels = hotelService.topRatedHotels();
        return Map.of("success", true, "data", hotels, "count", hotels.size());
    }

    @GetMapping("/newest")
    public Map<String, Object> newestHotels() {
        List<Map<String, Object>> hotels = hotelService.newestHotels();
        return Map.of("success", true, "data", hotels, "count", hotels.size());
    }

    @GetMapping({"/manager/my-hotels", "/mine"})
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> myHotels(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", hotelService.getManagerHotels(principal));
    }

    @GetMapping("/manager/{managerId}")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> hotelsByManager(
            @PathVariable Long managerId,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        // NS-24: a manager may list only their own hotels; admins may list anyone's.
        if (principal == null || (!principal.isAdmin() && !managerId.equals(principal.getId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only list your own hotels");
        }
        return Map.of("success", true, "data", hotelService.getHotelsByManagerId(managerId));
    }

    @GetMapping("/{id}")
    public Map<String, Object> getHotel(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", hotelService.getHotelDetails(id, principal));
    }

    @PostMapping({"", "/onboard"})
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> createHotel(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return hotelService.createHotel(req, principal);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> updateHotel(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return hotelService.updateHotel(id, req, principal);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> deleteHotel(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        hotelService.deleteHotel(id, principal);
        return Map.of("success", true, "message", "Hotel deactivated");
    }
}
