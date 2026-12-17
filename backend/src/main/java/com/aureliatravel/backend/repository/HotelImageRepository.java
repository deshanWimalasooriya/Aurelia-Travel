package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.HotelImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HotelImageRepository extends JpaRepository<HotelImage, Long> {
    List<HotelImage> findByHotelIdOrderByDisplayOrderAsc(Long hotelId);
    void deleteByHotelId(Long hotelId);
}
