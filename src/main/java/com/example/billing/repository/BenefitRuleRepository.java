package com.example.billing.repository;

import com.example.billing.model.BenefitRule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BenefitRuleRepository extends JpaRepository<BenefitRule, Long> {
}
