package com.aureliatravel.backend.assistant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

/**
 * Daily message and monthly spending limits. Each check and its update are one SQL statement, so
 * messages arriving at the same moment, or on several servers, can't slip past a limit together.
 */
@Component
public class AssistantLimits {

    private final JdbcTemplate jdbc;
    private final AssistantProperties properties;
    private final Clock clock = Clock.systemUTC();

    public AssistantLimits(JdbcTemplate jdbc, AssistantProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** Counts one message; false when today's limit is used up. */
    public boolean takeMessage(Long userId) {
        if (properties.messagesPerDay() < 1) return false;
        return jdbc.update("""
                INSERT INTO assistant_usage (user_id, day, messages) VALUES (?, ?, 1)
                ON CONFLICT (user_id, day) DO UPDATE SET messages = assistant_usage.messages + 1
                WHERE assistant_usage.messages < ?
                """, userId, LocalDate.now(clock), properties.messagesPerDay()) == 1;
    }

    /** Gives a message back when it couldn't be answered. */
    public void returnMessage(Long userId) {
        jdbc.update("UPDATE assistant_usage SET messages = messages - 1 WHERE user_id = ? AND day = ? AND messages > 0",
                userId, LocalDate.now(clock));
    }

    public int messagesLeft(Long userId) {
        Integer used = jdbc.queryForObject(
                "SELECT COALESCE(SUM(messages), 0) FROM assistant_usage WHERE user_id = ? AND day = ?",
                Integer.class, userId, LocalDate.now(clock));
        return Math.max(0, properties.messagesPerDay() - (used != null ? used : 0));
    }

    /** Sets aside the most a call can cost; false when the month's budget doesn't allow it. */
    public boolean reserve(BigDecimal amount) {
        if (!properties.isPaid()) return true;
        BigDecimal budget = properties.monthlyBudgetUsd();
        if (amount.compareTo(budget) > 0) return false;
        return jdbc.update("""
                INSERT INTO assistant_spending (month, spent_usd) VALUES (?, ?)
                ON CONFLICT (month) DO UPDATE SET spent_usd = assistant_spending.spent_usd + EXCLUDED.spent_usd
                WHERE assistant_spending.spent_usd + EXCLUDED.spent_usd <= ?
                """, month(), amount, budget) == 1;
    }

    /** Replaces a reservation with what the call really cost. */
    public void settle(BigDecimal reserved, BigDecimal actual) {
        if (!properties.isPaid()) return;
        jdbc.update("UPDATE assistant_spending SET spent_usd = GREATEST(0, spent_usd - ? + ?) WHERE month = ?",
                reserved, actual, month());
    }

    public void recordTokens(Long userId, long input, long output) {
        jdbc.update("""
                UPDATE assistant_usage SET input_tokens = input_tokens + ?, output_tokens = output_tokens + ?
                WHERE user_id = ? AND day = ?
                """, input, output, userId, LocalDate.now(clock));
    }

    private LocalDate month() {
        return LocalDate.now(clock).withDayOfMonth(1);
    }
}
