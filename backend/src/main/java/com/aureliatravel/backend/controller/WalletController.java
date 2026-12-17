package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.entity.PaymentMethod;
import com.aureliatravel.backend.repository.PaymentMethodRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Manages a traveler's tokenized saved payment cards (/api/wallet).
 */
@RestController
@RequestMapping("/api/wallet")
public class WalletController {

    private final PaymentMethodRepository paymentMethodRepository;

    public WalletController(PaymentMethodRepository paymentMethodRepository) {
        this.paymentMethodRepository = paymentMethodRepository;
    }

    @GetMapping
    public Map<String, Object> listCards(@AuthenticationPrincipal AuthUserPrincipal principal) {
        if (principal == null) {
            return Map.of("success", true, "data", List.of());
        }
        List<Map<String, Object>> cards = paymentMethodRepository
                .findByUserIdOrderByIsDefaultDescCreatedAtDesc(principal.getId())
                .stream()
                .map(this::toCardMap)
                .toList();
        return Map.of("success", true, "data", cards);
    }

    @PostMapping
    public Map<String, Object> addCard(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        String last4 = firstNonBlank(req, "card_last4", "card_last_four", "last4");
        if (last4 == null || last4.length() < 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid last 4 digits required");
        }
        if (last4.length() > 4) {
            last4 = last4.substring(last4.length() - 4);
        }

        String brand = firstNonBlank(req, "card_brand", "brand", "card_type");
        String token = firstNonBlank(req, "token_id", "provider_token");

        PaymentMethod pm = new PaymentMethod();
        pm.setUserId(principal.getId());
        pm.setProvider(firstNonBlank(req, "provider") != null ? firstNonBlank(req, "provider") : "stripe");
        pm.setBrand(brand != null ? brand : "Visa");
        pm.setLast4(last4);
        pm.setExpMonth(parseIntOrDefault(req.get("exp_month"), 12));
        pm.setExpYear(parseIntOrDefault(req.get("exp_year"), LocalDate.now().getYear() + 3));
        pm.setProviderToken(token != null ? token : "tok_saved_" + System.currentTimeMillis());
        pm.setIsDefault(Boolean.parseBoolean(String.valueOf(req.getOrDefault("is_default", false))));
        pm = paymentMethodRepository.save(pm);

        return Map.of("success", true, "data", toCardMap(pm));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteCard(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        PaymentMethod pm = paymentMethodRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Saved card not found"));
        if (!Objects.equals(pm.getUserId(), principal.getId()) && !principal.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not owner of saved payment method");
        }
        paymentMethodRepository.delete(pm);
        return Map.of("success", true, "message", "Payment method removed");
    }

    private Map<String, Object> toCardMap(PaymentMethod pm) {
        String brand = pm.getBrand() != null ? pm.getBrand() : "Card";
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", pm.getId());
        map.put("provider", pm.getProvider());
        map.put("brand", brand);
        map.put("card_brand", brand);
        map.put("last4", pm.getLast4());
        map.put("card_last_four", pm.getLast4());
        map.put("exp_month", pm.getExpMonth());
        map.put("exp_year", pm.getExpYear());
        map.put("is_default", pm.getIsDefault());
        return map;
    }

    private String firstNonBlank(Map<String, Object> req, String... keys) {
        for (String key : keys) {
            Object val = req.get(key);
            if (val != null) {
                String s = String.valueOf(val).trim();
                if (!s.isBlank() && !"null".equalsIgnoreCase(s)) {
                    return s;
                }
            }
        }
        return null;
    }

    private int parseIntOrDefault(Object val, int fallback) {
        if (val == null) return fallback;
        try {
            return Integer.parseInt(String.valueOf(val));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
