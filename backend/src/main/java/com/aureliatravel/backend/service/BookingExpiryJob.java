package com.aureliatravel.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Releases rooms held by bookings that were never confirmed (NS-13). Without it, abandoned or
 * scripted checkouts keep rooms out of stock forever.
 *
 * <p>Runs in the backend process (Supabase has no job scheduler we use). Safe to run on several
 * instances: each expiry locks the affected availability rows and re-checks the status.
 */
@Component
@ConditionalOnProperty(name = "aurelia.bookings.expiry-job.enabled", havingValue = "true", matchIfMissing = true)
public class BookingExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(BookingExpiryJob.class);

    private final BookingService bookingService;

    public BookingExpiryJob(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Scheduled(fixedDelayString = "${aurelia.bookings.expiry-job.interval-ms:300000}", initialDelay = 60_000)
    public void run() {
        try {
            bookingService.expireStaleBookings(Instant.now());
        } catch (Exception ex) {
            log.error("Booking expiry job failed", ex);
        }
    }
}
