package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.CommissionPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommissionPaymentRepository extends JpaRepository<CommissionPayment, Long> {
    List<CommissionPayment> findByManagerIdOrderByCreatedAtDesc(Long managerId);
    List<CommissionPayment> findAllByOrderByCreatedAtDesc();
}
