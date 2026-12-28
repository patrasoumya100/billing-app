package com.example.billing.repository;

import com.example.billing.model.StaffMoney;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StaffMoneyRepository extends JpaRepository<StaffMoney, Long> {

    List<StaffMoney> findByEmployeeIdOrderByDayAscIdAsc(Long employeeId);

    boolean existsByExpenseId(Long expenseId);
}
