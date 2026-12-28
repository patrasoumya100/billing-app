package com.example.billing.repository;

import com.example.billing.model.SalaryPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SalaryPaymentRepository extends JpaRepository<SalaryPayment, Long> {

    List<SalaryPayment> findByEmployeeIdOrderByMonthAsc(Long employeeId);

    List<SalaryPayment> findByEmployeeCounter(String counter);

    boolean existsByExpenseId(Long expenseId);
}
