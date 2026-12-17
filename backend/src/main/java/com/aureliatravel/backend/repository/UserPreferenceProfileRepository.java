package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.UserPreferenceProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserPreferenceProfileRepository extends JpaRepository<UserPreferenceProfile, Long> {
}
