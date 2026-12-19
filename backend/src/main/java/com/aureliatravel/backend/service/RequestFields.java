package com.aureliatravel.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.*;
import java.util.regex.Pattern;

/** Reads and range-checks values from a JSON request body; a bad value is a 400 the user can act on. */
final class RequestFields {

    private static final Pattern EMAIL = Pattern.compile("[^\\s@<>\"']+@[^\\s@<>\"']+\\.[^\\s@<>\"']+");
    private static final Pattern PHONE = Pattern.compile("\\+?[0-9][0-9 ()./-]{4,38}");
    private static final Pattern TIME = Pattern.compile("([01][0-9]|2[0-3]):[0-5][0-9]");

    private RequestFields() {
    }

    static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static String text(Map<String, Object> req, String key, int max, String whenBlank) {
        Object raw = req.get(key);
        String value = raw == null ? "" : String.valueOf(raw).trim();
        if (value.length() > max) {
            throw badRequest(key + " must be at most " + max + " characters");
        }
        return value.isEmpty() ? whenBlank : value;
    }

    static int parseInt(Object raw, String field, int min, int max) {
        int value;
        try {
            value = Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw badRequest(field + " must be a whole number");
        }
        if (value < min || value > max) {
            throw badRequest(field + " must be between " + min + " and " + max);
        }
        return value;
    }

    /** The forms send 1 and 0 or true and false. */
    static boolean parseBoolean(Object raw) {
        String value = String.valueOf(raw).trim();
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    /** An amount from 0 to max, rounded to cents. */
    static BigDecimal parseAmount(Object raw, String field, BigDecimal max) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw badRequest(field + " must be a number");
        }
        // The scale check comes first: rounding a number like 1e-900000000 would be very slow.
        if (Math.abs((long) amount.scale()) > 20 || amount.signum() < 0 || amount.compareTo(max) > 0) {
            throw badRequest(field + " must be between 0 and " + max.toPlainString());
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    /** Trimmed, without blanks or repeats. Accepts a list, or text split at the separator. */
    static List<String> parseList(Object raw, String separator, String field, int maxItems, int maxLength) {
        Collection<?> items = raw instanceof Collection<?> list ? list : Arrays.asList(String.valueOf(raw).split(separator));
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (Object item : items) {
            String value = item == null ? "" : String.valueOf(item).trim();
            if (value.length() > maxLength) {
                throw badRequest("Each entry in " + field + " must be at most " + maxLength + " characters");
            }
            if (!value.isEmpty()) result.add(value);
        }
        if (result.size() > maxItems) {
            throw badRequest("At most " + maxItems + " entries are allowed in " + field);
        }
        return new ArrayList<>(result);
    }

    static String email(Map<String, Object> req, String key) {
        String value = text(req, key, 255, null);
        if (value != null && !EMAIL.matcher(value).matches()) {
            throw badRequest("Enter a valid email address");
        }
        return value;
    }

    static String phone(Map<String, Object> req, String key) {
        String value = text(req, key, 40, null);
        if (value != null && !PHONE.matcher(value).matches()) {
            throw badRequest("Enter a valid phone number");
        }
        return value;
    }

    /** 24-hour HH:mm. */
    static String time(Map<String, Object> req, String key, String whenBlank) {
        String value = text(req, key, 8, whenBlank);
        if (!TIME.matcher(value).matches()) {
            throw badRequest(key + " must be a time like 14:00");
        }
        return value;
    }

    /**
     * A public web address. Guests see it as a link, so only http and https are allowed (no
     * javascript: or data:), and no user:password@ part that could disguise the real site.
     */
    static String website(Map<String, Object> req, String key) {
        String value = text(req, key, 290, null);
        if (value == null) return null;
        if (!value.contains("://")) value = "https://" + value;
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("http") || scheme.equals("https"))
                    && uri.getHost() != null && uri.getHost().contains(".") && uri.getRawUserInfo() == null) {
                return value;
            }
        } catch (URISyntaxException ex) {
            // Falls through to the same message.
        }
        throw badRequest("Enter a valid website address, like https://example.com");
    }
}
