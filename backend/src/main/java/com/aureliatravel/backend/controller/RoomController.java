package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.HotelService;
import com.aureliatravel.backend.service.RoomService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    private static final String MANAGERS = "hasAnyRole('HOTEL_MANAGER','ADMIN')";

    private final HotelService hotelService;
    private final RoomService roomService;

    public RoomController(HotelService hotelService, RoomService roomService) {
        this.hotelService = hotelService;
        this.roomService = roomService;
    }

    /** Public: the rooms guests can book. */
    @GetMapping("/hotel/{hotelId}")
    public Map<String, Object> getRoomsByHotel(
            @PathVariable Long hotelId,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", hotelService.getRoomsByHotel(hotelId, principal));
    }

    /** The caller's rooms, hidden ones included. Other GETs under /api/rooms are public, so the role check matters. */
    @GetMapping("/mine")
    @PreAuthorize(MANAGERS)
    public Map<String, Object> myRooms(
            @RequestParam(required = false) Long hotelId,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", roomService.listManagedRooms(hotelId, principal));
    }

    @PostMapping
    @PreAuthorize(MANAGERS)
    public Map<String, Object> createRoom(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        long hotelId;
        try {
            hotelId = Long.parseLong(String.valueOf(req.get("hotel_id")));
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose the hotel this room belongs to");
        }
        return Map.of("success", true, "data", roomService.createRoom(hotelId, req, principal));
    }

    @PostMapping("/hotel/{hotelId}")
    @PreAuthorize(MANAGERS)
    public Map<String, Object> createRoomForHotel(
            @PathVariable Long hotelId,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", roomService.createRoom(hotelId, req, principal));
    }

    @PutMapping("/{id}")
    @PreAuthorize(MANAGERS)
    public Map<String, Object> updateRoom(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", roomService.updateRoom(id, req, principal));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(MANAGERS)
    public Map<String, Object> deleteRoom(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        roomService.deleteRoom(id, principal);
        return Map.of("success", true, "message", "Room deleted");
    }
}
