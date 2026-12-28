package com.example.billing.repository;

import com.example.billing.model.PayRule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayRuleRepository extends JpaRepository<PayRule, Long> {
}
