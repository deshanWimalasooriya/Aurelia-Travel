package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.service.HotelService;
import org.springframework.security.access.prepost.PreAuthorize;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    private final HotelService hotelService;

    public RoomController(HotelService hotelService) {
        this.hotelService = hotelService;
    }

    @GetMapping("/hotel/{hotelId}")
    public Map<String, Object> getRoomsByHotel(
            @PathVariable Long hotelId,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        List<Map<String, Object>> rooms = hotelService.getRoomsByHotel(hotelId, principal);
        return Map.of("success", true, "data", rooms);
    }

    @PostMapping("/hotel/{hotelId}")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> createRoom(
            @PathVariable Long hotelId,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", hotelService.createRoom(hotelId, req, principal));
    }
}
