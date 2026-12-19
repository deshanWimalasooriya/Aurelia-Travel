package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.Amenity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AmenityRepository extends JpaRepository<Amenity, Long> {

    @Query(value = """
            SELECT a.name FROM amenities a
            INNER JOIN hotel_amenities ha ON ha.amenity_id = a.id
            WHERE ha.hotel_id = :hotelId
            ORDER BY a.name ASC
            """, nativeQuery = true)
    List<String> findNamesByHotelId(@Param("hotelId") Long hotelId);

    @Modifying
    @Query(value = "DELETE FROM hotel_amenities WHERE hotel_id = :hotelId", nativeQuery = true)
    void unlinkAll(@Param("hotelId") Long hotelId);

    @Modifying
    @Query(value = "INSERT INTO hotel_amenities (hotel_id, amenity_id) VALUES (:hotelId, :amenityId)", nativeQuery = true)
    void link(@Param("hotelId") Long hotelId, @Param("amenityId") Long amenityId);
}
