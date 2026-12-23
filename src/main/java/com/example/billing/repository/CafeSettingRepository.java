package com.example.billing.repository;

import com.example.billing.model.CafeSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CafeSettingRepository extends JpaRepository<CafeSetting, Long> {
}
