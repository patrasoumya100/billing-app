package com.example.billing.repository;

import com.example.billing.model.FactorySetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FactorySettingRepository extends JpaRepository<FactorySetting, Long> {
}
