package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.Hotel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HotelRepository extends JpaRepository<Hotel, Long> {
    List<Hotel> findByManagerIdOrderByCreatedAtDesc(Long managerId);
    List<Hotel> findByIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc(String status);
    List<Hotel> findByCityIgnoreCaseAndIsActiveTrueAndStatusIgnoreCaseOrderByRatingDesc(String city, String status);

    @Query("""
            SELECT h FROM Hotel h
            WHERE h.isActive = true
              AND LOWER(h.status) = 'approved'
              AND (:city IS NULL OR :city = '' OR LOWER(h.city) LIKE LOWER(CONCAT('%', :city, '%')))
              AND (:propertyType IS NULL OR :propertyType = '' OR LOWER(h.propertyType) = LOWER(:propertyType))
            ORDER BY h.rating DESC, h.id DESC
            """)
    List<Hotel> searchApproved(@Param("city") String city, @Param("propertyType") String propertyType);
}
