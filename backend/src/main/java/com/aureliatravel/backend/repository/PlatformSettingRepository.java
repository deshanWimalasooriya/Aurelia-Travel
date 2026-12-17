package com.aureliatravel.backend.repository;

import com.aureliatravel.backend.entity.PlatformSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, Long> {
}
