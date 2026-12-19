package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface RoomRepository extends JpaRepository<Room, Long> {
    List<Room> findByHotelIdAndIsActiveTrueOrderByPricePerNightAsc(Long hotelId);
    List<Room> findByHotelIdInAndDeletedAtIsNullOrderByCreatedAtDesc(List<Long> hotelIds);
    List<Room> findByHotelIdInAndPricePerNightLessThanEqual(List<Long> hotelIds, BigDecimal maxPrice);

    @Query(value = "SELECT image_url FROM room_images WHERE room_id = :roomId ORDER BY is_primary DESC, id ASC", nativeQuery = true)
    List<String> findImageUrlsByRoomId(@Param("roomId") Long roomId);
}
