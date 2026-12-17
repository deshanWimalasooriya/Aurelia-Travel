package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.service.AdminLocationService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/locations")
@PreAuthorize("hasRole('ADMIN')")
public class AdminLocationController {

    private final AdminLocationService adminLocationService;

    public AdminLocationController(AdminLocationService adminLocationService) {
        this.adminLocationService = adminLocationService;
    }

    @GetMapping
    public Map<String, Object> listLocations(
            @RequestParam(required = false) String province,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String search
    ) {
        return adminLocationService.listLocations(province, district, category, search);
    }

    @PostMapping
    public Map<String, Object> createLocation(@RequestBody Map<String, Object> req) {
        return adminLocationService.createLocation(req);
    }

    @PutMapping("/{id}")
    public Map<String, Object> updateLocation(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        return adminLocationService.updateLocation(id, req);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteLocation(@PathVariable Long id) {
        return adminLocationService.deleteLocation(id);
    }

    @GetMapping("/export")
    public ResponseEntity<String> exportCsv() {
        String csv = adminLocationService.exportLocationsCsv();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=srilanka_ml_locations.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }
}
