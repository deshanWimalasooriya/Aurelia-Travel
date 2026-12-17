package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.PaymentMethod;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, Long> {
    List<PaymentMethod> findByUserIdOrderByIsDefaultDescCreatedAtDesc(Long userId);
}
