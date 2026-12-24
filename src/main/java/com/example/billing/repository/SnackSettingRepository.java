package com.example.billing.repository;

import com.example.billing.model.SnackSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SnackSettingRepository extends JpaRepository<SnackSetting, Long> {
}
