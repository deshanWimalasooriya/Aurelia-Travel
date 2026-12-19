package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    List<ChatMessage> findByUserIdOrderByCreatedAtAsc(Long userId);

    /** Marks the messages written by the traveller/manager as seen by support. */
    @Modifying(clearAutomatically = true)
    @Query("update ChatMessage m set m.isRead = true where m.userId = :userId and m.isRead = false and m.sender = 'user'")
    int markUserMessagesRead(@Param("userId") Long userId);

    /** Marks support replies as seen by the user. */
    @Modifying(clearAutomatically = true)
    @Query("update ChatMessage m set m.isRead = true where m.userId = :userId and m.isRead = false and m.sender <> 'user'")
    int markRepliesRead(@Param("userId") Long userId);
}
