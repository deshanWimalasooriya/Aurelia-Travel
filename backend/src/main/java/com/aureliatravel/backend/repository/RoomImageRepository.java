package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.RoomImage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomImageRepository extends JpaRepository<RoomImage, Long> {
    void deleteByRoomId(Long roomId);
}
