package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailAndDeletedAtIsNull(String email);
    Optional<User> findByVerificationToken(String token);
    Optional<User> findByIdAndDeletedAtIsNull(Long id);
    List<User> findAllByDeletedAtIsNullOrderByCreatedAtDesc();
    boolean existsByEmailAndDeletedAtIsNull(String email);
}
