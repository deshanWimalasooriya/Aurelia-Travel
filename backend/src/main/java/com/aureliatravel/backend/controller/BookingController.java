package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.BookingService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping("/guest")
    public Map<String, Object> createGuestBooking(@RequestBody Map<String, Object> req) {
        return bookingService.createBooking(req, null);
    }

    /** Guest confirmation: needs the {@code guest_token} returned when the booking was created (NS-01). */
    @PutMapping("/guest/{id}/confirm")
    public Map<String, Object> confirmGuestBooking(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> req) {
        return bookingService.confirmBooking(id, req, null);
    }

    @PostMapping
    public Map<String, Object> createBooking(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return bookingService.createBooking(req, principal);
    }

    @PutMapping("/{id}/confirm")
    public Map<String, Object> confirmBooking(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return bookingService.confirmBooking(id, req, principal);
    }

    @GetMapping("/my-bookings")
    public Map<String, Object> myBookings(@AuthenticationPrincipal AuthUserPrincipal principal) {
        List<Map<String, Object>> bookings = bookingService.myBookings(principal);
        return Map.of("success", true, "data", bookings);
    }

    @GetMapping("/manager/all")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> managerBookings(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", bookingService.managerBookings(principal));
    }

    /** The guest directory: people who have stayed, or will stay, at the manager's hotels. */
    @GetMapping("/manager/guests")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> managerGuests(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", bookingService.managerGuests(principal));
    }

    @GetMapping("/hotel/{hotelId}")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> hotelBookings(
            @PathVariable Long hotelId,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", bookingService.hotelBookings(hotelId, principal));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> updateStatus(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return bookingService.updateStatus(id, String.valueOf(req.getOrDefault("status", "confirmed")), principal);
    }

    @GetMapping("/{id}")
    public Map<String, Object> getBooking(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", bookingService.getById(id, principal));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteBooking(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        // Kept as DELETE for the existing frontend; the booking is cancelled, not erased (NS-14).
        return bookingService.cancelBooking(id, principal);
    }
}
