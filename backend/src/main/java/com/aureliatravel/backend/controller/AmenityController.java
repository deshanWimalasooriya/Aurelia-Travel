package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.service.HotelService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/amenities")
public class AmenityController {

    private final HotelService hotelService;

    public AmenityController(HotelService hotelService) {
        this.hotelService = hotelService;
    }

    @GetMapping
    public Map<String, Object> listAmenities(@RequestParam(required = false, defaultValue = "false") boolean grouped) {
        return Map.of("success", true, "data", hotelService.listAmenities(grouped));
    }
}
