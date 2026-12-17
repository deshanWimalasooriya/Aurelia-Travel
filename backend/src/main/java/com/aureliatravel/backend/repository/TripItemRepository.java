package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.TripItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TripItemRepository extends JpaRepository<TripItem, Long> {
    List<TripItem> findByTripIdOrderByDayNumberAscStopOrderAsc(Long tripId);
    void deleteByTripId(Long tripId);
}
