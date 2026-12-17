package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.TripBehaviorEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TripBehaviorEventRepository extends JpaRepository<TripBehaviorEvent, Long> {
    List<TripBehaviorEvent> findTop20ByUserIdOrderByCreatedAtDesc(Long userId);
}
