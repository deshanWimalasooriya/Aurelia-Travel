package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.Booking;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    List<Booking> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Booking> findByHotelIdOrderByCreatedAtDesc(Long hotelId);
    List<Booking> findByHotelIdInOrderByCreatedAtDesc(List<Long> hotelIds);
    Optional<Booking> findByBookingReference(String bookingReference);
    boolean existsByRoomIdAndStatusInAndCheckOutAfter(Long roomId, java.util.Collection<String> statuses, java.time.LocalDate date);

    /**
     * Loads a booking to change its status. The row lock makes simultaneous changes wait for each
     * other, so one booking can't give its rooms back twice.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.id = :id")
    Optional<Booking> findAndLockById(@Param("id") Long id);

    /** Locked for the same reason; bookings confirmed in the meantime drop out of the result. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Booking> findByStatusAndCreatedAtBefore(String status, java.time.Instant cutoff);
}
