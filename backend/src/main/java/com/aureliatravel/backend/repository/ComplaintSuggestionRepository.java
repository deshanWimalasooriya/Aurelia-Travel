package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.ComplaintSuggestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ComplaintSuggestionRepository extends JpaRepository<ComplaintSuggestion, Long> {
    List<ComplaintSuggestion> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<ComplaintSuggestion> findAllByOrderByCreatedAtDesc();
}
