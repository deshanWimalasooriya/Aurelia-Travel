package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.Booking;
import com.aureliatravel.backend.repository.BookingRepository;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.*;
import java.util.function.Function;

/** Figures for the admin overview and the home page, always counted from the database. */
@Service
public class PlatformStatsService {

    static final int CHART_MONTHS = 6;
    /** Holds, expired and cancelled bookings earn nothing. */
    private static final Set<String> EARNING = Set.of("confirmed", "completed");

    private final BookingRepository bookingRepository;
    private final HotelRepository hotelRepository;
    private final UserRepository userRepository;

    public PlatformStatsService(BookingRepository bookingRepository, HotelRepository hotelRepository, UserRepository userRepository) {
        this.bookingRepository = bookingRepository;
        this.hotelRepository = hotelRepository;
        this.userRepository = userRepository;
    }

    public int publicHotelCount() {
        return hotelRepository.findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc("approved").size();
    }

    public Map<String, Object> stats() {
        List<Booking> bookings = earningBookings();
        BigDecimal revenue = sum(bookings, Booking::getTotalPrice);
        int hotels = publicHotelCount();
        int users = userRepository.findAllByDeletedAtIsNullOrderByCreatedAtDesc().size();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("stats", List.of(
                Map.of("label", "Total Bookings", "value", bookings.size()),
                Map.of("label", "Gross Booking Volume", "value",
                        "$" + String.format(Locale.ENGLISH, "%,d", revenue.setScale(0, RoundingMode.HALF_UP).toBigInteger())),
                Map.of("label", "Active Hotels", "value", hotels),
                Map.of("label", "Registered Users", "value", users)
        ));
        out.put("data", Map.of(
                "totalUsers", users,
                "totalHotels", hotels,
                "totalBookings", bookings.size(),
                "totalRevenue", revenue,
                "totalCommission", sum(bookings, Booking::getCommission)
        ));
        return out;
    }

    /** Booking value per month the bookings were made in, for the last {@link #CHART_MONTHS} months. */
    public Map<String, Object> analytics(Instant now) {
        List<Booking> bookings = earningBookings();
        YearMonth current = monthOf(now);
        Map<YearMonth, BigDecimal> months = new TreeMap<>();
        for (int i = 0; i < CHART_MONTHS; i++) {
            months.put(current.minusMonths(i), BigDecimal.ZERO);
        }
        for (Booking b : bookings) {
            if (b.getCreatedAt() != null && b.getTotalPrice() != null) {
                months.computeIfPresent(monthOf(b.getCreatedAt()), (month, total) -> total.add(b.getTotalPrice()));
            }
        }
        List<Map<String, Object>> chart = months.entrySet().stream()
                .map(e -> Map.<String, Object>of(
                        "name", e.getKey().getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                        "value", e.getValue()))
                .toList();

        BigDecimal revenue = sum(bookings, Booking::getTotalPrice);
        BigDecimal commission = sum(bookings, Booking::getCommission);
        return Map.of("success", true, "revenue", chart, "summary", Map.of(
                "totalRevenue", revenue,
                "totalCommission", commission,
                "netIncome", revenue.subtract(commission)));
    }

    private static YearMonth monthOf(Instant instant) {
        return YearMonth.from(instant.atZone(ZoneId.of("Asia/Colombo")));
    }

    private List<Booking> earningBookings() {
        return bookingRepository.findAll().stream()
                .filter(b -> b.getStatus() != null && EARNING.contains(b.getStatus().toLowerCase(Locale.ROOT)))
                .toList();
    }

    private static BigDecimal sum(List<Booking> bookings, Function<Booking, BigDecimal> amount) {
        return bookings.stream().map(amount).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
