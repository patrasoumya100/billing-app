package com.example.billing.repository;

import com.example.billing.model.Advance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AdvanceRepository extends JpaRepository<Advance, Long> {

    List<Advance> findByEmployeeIdOrderByDayAscIdAsc(Long employeeId);

    List<Advance> findByEmployeeCounter(String counter);

    boolean existsByExpenseId(Long expenseId);
}
