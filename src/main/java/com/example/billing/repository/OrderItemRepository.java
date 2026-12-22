package com.example.billing.repository;

import com.example.billing.model.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
@Query("SELECT oi.particular, SUM(oi.quantity) " +
        "FROM OrderItem oi " +
        "JOIN oi.order o " + // Use oi.order instead of oi.customerOrder
        "WHERE o.date BETWEEN :startDate AND :endDate " + // Use o.date instead of co.date
        "GROUP BY oi.particular " +
        "ORDER BY SUM(oi.quantity) DESC")
List<Object[]> findParticularSalesBetweenDates(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

}
