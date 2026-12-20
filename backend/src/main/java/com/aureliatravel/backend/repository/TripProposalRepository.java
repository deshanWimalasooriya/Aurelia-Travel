package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.TripProposal;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TripProposalRepository extends JpaRepository<TripProposal, Long> {
    void deleteByTripIdAndStatus(Long tripId, String status);
}
