package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.TouristPlace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TouristPlaceRepository extends JpaRepository<TouristPlace, Long> {

    List<TouristPlace> findByIsActiveTrueOrderByPopularityScoreDesc();

    List<TouristPlace> findByCityIgnoreCaseAndIsActiveTrueOrderByPopularityScoreDesc(String city);

    @Query("""
            SELECT tp FROM TouristPlace tp
            WHERE (:includeInactive = true OR tp.isActive = true)
              AND (:province IS NULL OR :province = '' OR LOWER(tp.province) = LOWER(:province))
              AND (:district IS NULL OR :district = '' OR LOWER(tp.district) = LOWER(:district))
              AND (:category IS NULL OR :category = '' OR LOWER(tp.category) = LOWER(:category))
              AND (:search IS NULL OR :search = ''
                   OR LOWER(tp.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(tp.city) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(tp.district) LIKE LOWER(CONCAT('%', :search, '%')))
            ORDER BY tp.province ASC, tp.district ASC, tp.popularityScore DESC
            """)
    List<TouristPlace> filterLocations(
            @Param("province") String province,
            @Param("district") String district,
            @Param("category") String category,
            @Param("search") String search,
            @Param("includeInactive") boolean includeInactive
    );
}
