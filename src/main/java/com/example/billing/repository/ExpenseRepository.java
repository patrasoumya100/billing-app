package com.example.billing.repository;

import com.example.billing.model.Expense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    List<Expense> findByCounterAndSpentOnBetweenOrderBySpentOnAscIdAsc(String counter, LocalDate from, LocalDate to);

    @Query("SELECT DISTINCT e.type FROM Expense e WHERE e.counter = :counter AND e.cancelled = false")
    List<String> types(@Param("counter") String counter);
}
