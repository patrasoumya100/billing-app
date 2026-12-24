package com.example.billing.repository;

import com.example.billing.model.CustomerSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerSettingRepository extends JpaRepository<CustomerSetting, Long> {
}
