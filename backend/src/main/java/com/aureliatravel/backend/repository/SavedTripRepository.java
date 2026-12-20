package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.SavedTrip;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavedTripRepository extends JpaRepository<SavedTrip, Long> {
    List<SavedTrip> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<SavedTrip> findByUserIdOrderByUpdatedAtDesc(Long userId);
    List<SavedTrip> findByUserIdAndStatusIgnoreCaseOrderByUpdatedAtDesc(Long userId, String status);
    Optional<SavedTrip> findByShareUuid(UUID shareUuid);

    /** Holds the row until the transaction ends, so two changes to one trip run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM SavedTrip t WHERE t.id = :id")
    Optional<SavedTrip> findAndLockById(@Param("id") Long id);
}
