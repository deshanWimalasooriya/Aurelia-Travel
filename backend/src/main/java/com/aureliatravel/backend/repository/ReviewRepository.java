package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.Review;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReviewRepository extends JpaRepository<Review, Long> {
    List<Review> findByHotelIdOrderByCreatedAtDesc(Long hotelId);
    List<Review> findTop12ByOrderByCreatedAtDesc();
}
