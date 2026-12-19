package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.RoomAvailability;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RoomAvailabilityRepository extends JpaRepository<RoomAvailability, Long> {

    /**
     * Acquires a PostgreSQL row-level FOR UPDATE lock across all dates of a stay
     * to prevent concurrent double-booking race conditions.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT ra FROM RoomAvailability ra
            WHERE ra.roomId = :roomId
              AND ra.availableDate >= :checkIn
              AND ra.availableDate < :checkOut
            ORDER BY ra.availableDate ASC
            """)
    List<RoomAvailability> findAndLockForStay(
            @Param("roomId") Long roomId,
            @Param("checkIn") LocalDate checkIn,
            @Param("checkOut") LocalDate checkOut
    );

    /** Locks every remaining night of a room, so a stock change can't race with a booking. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ra FROM RoomAvailability ra WHERE ra.roomId = :roomId AND ra.availableDate >= :from ORDER BY ra.availableDate ASC")
    List<RoomAvailability> findAndLockFrom(@Param("roomId") Long roomId, @Param("from") LocalDate from);

    Optional<RoomAvailability> findByRoomIdAndAvailableDate(Long roomId, LocalDate availableDate);
}
