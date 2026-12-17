package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.SavedTrip;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavedTripRepository extends JpaRepository<SavedTrip, Long> {
    List<SavedTrip> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<SavedTrip> findByUserIdOrderByUpdatedAtDesc(Long userId);
    List<SavedTrip> findByUserIdAndStatusIgnoreCaseOrderByUpdatedAtDesc(Long userId, String status);
    Optional<SavedTrip> findByShareUuid(UUID shareUuid);
}
