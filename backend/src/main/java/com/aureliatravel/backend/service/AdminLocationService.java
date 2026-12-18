package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.TouristPlace;
import com.aureliatravel.backend.repository.TouristPlaceRepository;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;

/**
 * Provides Super Admin CRUD, cascading Province/District filtering, and ML CSV dataset export.
 */
@Service
public class AdminLocationService {

    /** NS-28: image URL allow-list; defaults apply when not injected (unit tests). */
    private ImageUrlPolicy imageUrlPolicy = ImageUrlPolicy.defaults();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setImageUrlPolicy(ImageUrlPolicy imageUrlPolicy) {
        this.imageUrlPolicy = imageUrlPolicy;
    }

    private final TouristPlaceRepository placeRepository;

    public AdminLocationService(TouristPlaceRepository placeRepository) {
        this.placeRepository = placeRepository;
    }

    public Map<String, Object> listLocations(String province, String district, String category, String search) {
        List<TouristPlace> items = placeRepository.filterLocations(province, district, category, search, false);

        Map<String, Long> byProvince = new LinkedHashMap<>();
        Map<String, Long> byDistrict = new LinkedHashMap<>();
        for (TouristPlace tp : items) {
            byProvince.merge(tp.getProvince(), 1L, Long::sum);
            byDistrict.merge(tp.getDistrict(), 1L, Long::sum);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("count", items.size());
        result.put("data", items.stream().map(this::toLocationDto).toList());
        result.put("countsByProvince", byProvince);
        result.put("countsByDistrict", byDistrict);
        return result;
    }

    @Transactional
    public Map<String, Object> createLocation(Map<String, Object> req) {
        TouristPlace tp = new TouristPlace();
        applyFields(tp, req);
        tp = placeRepository.save(tp);
        return Map.of("success", true, "data", toLocationDto(tp));
    }

    @Transactional
    public Map<String, Object> updateLocation(Long id, Map<String, Object> req) {
        TouristPlace tp = placeRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Location not found"));
        applyFields(tp, req);
        tp = placeRepository.save(tp);
        return Map.of("success", true, "data", toLocationDto(tp));
    }

    @Transactional
    public Map<String, Object> deleteLocation(Long id) {
        TouristPlace tp = placeRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Location not found"));
        tp.setIsActive(false);
        placeRepository.save(tp);
        return Map.of("success", true, "message", "Location archived");
    }

    public String exportLocationsCsv() {
        List<TouristPlace> places = placeRepository.findByIsActiveTrueOrderByPopularityScoreDesc();
        StringBuilder sb = new StringBuilder();
        sb.append("id,name,province,district,city,category,latitude,longitude,budget_tier,entry_fee_usd,")
                .append("estimated_duration_mins,requires_own_vehicle,road_accessibility,best_time_of_day,")
                .append("crowd_level,is_indoor,weather_sensitivity,rating,popularity_score,vibe_tags,ideal_partners\n");

        for (TouristPlace tp : places) {
            sb.append(tp.getId()).append(',')
                    .append(csvEscape(tp.getName())).append(',')
                    .append(csvEscape(tp.getProvince())).append(',')
                    .append(csvEscape(tp.getDistrict())).append(',')
                    .append(csvEscape(tp.getCity())).append(',')
                    .append(csvEscape(tp.getCategory())).append(',')
                    .append(tp.getLatitude()).append(',')
                    .append(tp.getLongitude()).append(',')
                    .append(csvEscape(tp.getBudgetTier())).append(',')
                    .append(tp.getEntryFeeUsd()).append(',')
                    .append(tp.getEstimatedDurationMins()).append(',')
                    .append(tp.getRequiresOwnVehicle()).append(',')
                    .append(csvEscape(tp.getRoadAccessibility())).append(',')
                    .append(csvEscape(tp.getBestTimeOfDay())).append(',')
                    .append(csvEscape(tp.getCrowdLevel())).append(',')
                    .append(tp.getIsIndoor()).append(',')
                    .append(csvEscape(tp.getWeatherSensitivity())).append(',')
                    .append(tp.getRating()).append(',')
                    .append(tp.getPopularityScore()).append(',')
                    .append(csvEscape(String.join("|", tp.getVibeTags()))).append(',')
                    .append(csvEscape(String.join("|", tp.getIdealPartners())))
                    .append('\n');
        }
        return sb.toString();
    }

    private void applyFields(TouristPlace tp, Map<String, Object> req) {
        tp.setName(str(req.get("name"), tp.getName()));
        tp.setProvince(str(req.get("province"), tp.getProvince() != null ? tp.getProvince() : "Central"));
        tp.setDistrict(str(req.get("district"), tp.getDistrict() != null ? tp.getDistrict() : "Kandy"));
        tp.setCity(str(req.get("city"), tp.getDistrict()));
        tp.setCategory(str(req.get("category"), tp.getCategory() != null ? tp.getCategory() : "Nature"));
        tp.setDescription(str(req.get("description"), tp.getDescription()));
        if (req.get("latitude") != null) tp.setLatitude(new BigDecimal(String.valueOf(req.get("latitude"))));
        if (req.get("longitude") != null) tp.setLongitude(new BigDecimal(String.valueOf(req.get("longitude"))));
        if (req.get("vibe_tags") instanceof List<?> vt) {
            tp.setVibeTags(vt.stream().map(String::valueOf).toList());
        } else if (req.get("vibeTags") instanceof List<?> vt) {
            tp.setVibeTags(vt.stream().map(String::valueOf).toList());
        }
        if (req.get("ideal_partners") instanceof List<?> ip) {
            tp.setIdealPartners(ip.stream().map(String::valueOf).toList());
        } else if (req.get("idealPartners") instanceof List<?> ip) {
            tp.setIdealPartners(ip.stream().map(String::valueOf).toList());
        }
        tp.setBudgetTier(str(req.get("budget_tier"), str(req.get("budgetTier"), tp.getBudgetTier())));
        Object fee = req.get("entry_fee_usd") != null ? req.get("entry_fee_usd") : req.get("entryFeeUsd");
        if (fee != null) tp.setEntryFeeUsd(new BigDecimal(String.valueOf(fee)));
        Object mins = req.get("estimated_duration_mins") != null ? req.get("estimated_duration_mins") : req.get("estimatedDurationMins");
        if (mins != null) tp.setEstimatedDurationMins(Integer.parseInt(String.valueOf(mins)));
        Object ownVeh = req.get("requires_own_vehicle") != null ? req.get("requires_own_vehicle") : req.get("requiresOwnVehicle");
        if (ownVeh != null) tp.setRequiresOwnVehicle(Boolean.parseBoolean(String.valueOf(ownVeh)));
        tp.setRoadAccessibility(str(req.get("road_accessibility"), str(req.get("roadAccessibility"), tp.getRoadAccessibility())));
        tp.setBestTimeOfDay(str(req.get("best_time_of_day"), str(req.get("bestTimeOfDay"), tp.getBestTimeOfDay())));
        tp.setCrowdLevel(str(req.get("crowd_level"), str(req.get("crowdLevel"), tp.getCrowdLevel())));
        Object indoor = req.get("is_indoor") != null ? req.get("is_indoor") : req.get("isIndoor");
        if (indoor != null) tp.setIsIndoor(Boolean.parseBoolean(String.valueOf(indoor)));
        tp.setWeatherSensitivity(str(req.get("weather_sensitivity"), str(req.get("weatherSensitivity"), tp.getWeatherSensitivity())));
        if (req.get("rating") != null) tp.setRating(new BigDecimal(String.valueOf(req.get("rating"))));
        Object pop = req.get("popularity_score") != null ? req.get("popularity_score") : req.get("popularityScore");
        if (pop != null) tp.setPopularityScore(new BigDecimal(String.valueOf(pop)));
        Object img = req.get("image_url") != null ? req.get("image_url") : req.get("imageUrl");
        if (img != null) tp.setImageUrl(imageUrlPolicy.requireAllowed(String.valueOf(img), "image_url"));
    }

    public Map<String, Object> toLocationDto(TouristPlace tp) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", tp.getId());
        map.put("name", tp.getName());
        map.put("province", tp.getProvince());
        map.put("district", tp.getDistrict());
        map.put("city", tp.getCity());
        map.put("category", tp.getCategory());
        map.put("description", tp.getDescription());
        map.put("latitude", tp.getLatitude());
        map.put("longitude", tp.getLongitude());
        map.put("vibe_tags", tp.getVibeTags());
        map.put("ideal_partners", tp.getIdealPartners());
        map.put("budget_tier", tp.getBudgetTier());
        map.put("entry_fee_usd", tp.getEntryFeeUsd());
        map.put("estimated_duration_mins", tp.getEstimatedDurationMins());
        map.put("requires_own_vehicle", tp.getRequiresOwnVehicle());
        map.put("road_accessibility", tp.getRoadAccessibility());
        map.put("best_time_of_day", tp.getBestTimeOfDay());
        map.put("crowd_level", tp.getCrowdLevel());
        map.put("is_indoor", tp.getIsIndoor());
        map.put("weather_sensitivity", tp.getWeatherSensitivity());
        map.put("rating", tp.getRating());
        map.put("popularity_score", tp.getPopularityScore());
        map.put("is_active", tp.getIsActive());
        map.put("image_url", tp.getImageUrl());
        return map;
    }

    private String str(Object obj, String fallback) {
        if (obj == null) return fallback;
        String s = String.valueOf(obj).trim();
        return s.isBlank() ? fallback : s;
    }

    private String csvEscape(String value) {
        if (value == null) return "";
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }
}
