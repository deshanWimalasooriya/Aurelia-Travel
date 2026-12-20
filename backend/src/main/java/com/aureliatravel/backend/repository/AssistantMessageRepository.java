package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.AssistantMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

public interface AssistantMessageRepository extends JpaRepository<AssistantMessage, Long> {

    List<AssistantMessage> findTop50ByTripIdAndUserIdOrderByIdDesc(Long tripId, Long userId);

    @Modifying
    @Transactional
    @Query("DELETE FROM AssistantMessage m WHERE m.tripId = :tripId AND m.userId = :userId")
    int deleteConversation(@Param("tripId") Long tripId, @Param("userId") Long userId);

    @Modifying
    @Transactional
    @Query("DELETE FROM AssistantMessage m WHERE m.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
