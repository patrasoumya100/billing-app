package com.example.billing.repository;

import com.example.billing.model.BenefitDeposit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BenefitDepositRepository extends JpaRepository<BenefitDeposit, Long> {

    List<BenefitDeposit> findByCounterOrderByPaidOnDescIdDesc(String counter);

    boolean existsByExpenseId(Long expenseId);
}
