package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.Booking;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    List<Booking> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Booking> findByHotelIdOrderByCreatedAtDesc(Long hotelId);
    List<Booking> findByHotelIdInOrderByCreatedAtDesc(List<Long> hotelIds);
    Optional<Booking> findByBookingReference(String bookingReference);
    boolean existsByRoomIdAndStatusInAndCheckOutAfter(Long roomId, java.util.Collection<String> statuses, java.time.LocalDate date);
    List<Booking> findByStatusAndCreatedAtBefore(String status, java.time.Instant cutoff);
}
