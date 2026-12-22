package com.example.billing.repository;

import com.example.billing.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface CustomerOrderRepository extends JpaRepository<Order, Long> {
    @Query("SELECT o.name, SUM(o.totalPayable) FROM Order o WHERE o.date BETWEEN :startDate AND :endDate GROUP BY o.name ORDER BY SUM(o.totalPayable) DESC")
    List<Object[]> findCustomerSalesBetweenDates(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
}
