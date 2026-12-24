package com.example.billing.repository;

import com.example.billing.dto.CustomerItemSales;
import com.example.billing.dto.ItemMovement;
import com.example.billing.dto.ParticularSales;
import com.example.billing.model.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    @Query("SELECT new com.example.billing.dto.ParticularSales(oi.particular, SUM(oi.quantity)) "
            + "FROM OrderItem oi JOIN oi.order o WHERE o.date BETWEEN :startDate AND :endDate "
            + "GROUP BY oi.particular ORDER BY SUM(oi.quantity) DESC")
    List<ParticularSales> findParticularSalesBetweenDates(@Param("startDate") LocalDate startDate,
                                                          @Param("endDate") LocalDate endDate);

    @Query("SELECT new com.example.billing.dto.CustomerItemSales(o.name, oi.particular, SUM(oi.quantity)) "
            + "FROM OrderItem oi JOIN oi.order o WHERE o.date BETWEEN :startDate AND :endDate "
            + "GROUP BY o.name, oi.particular ORDER BY SUM(oi.quantity) DESC, oi.particular")
    List<CustomerItemSales> findCustomerItemsBetweenDates(@Param("startDate") LocalDate startDate,
                                                          @Param("endDate") LocalDate endDate);

    /** Item name, quantity and what was charged for it, the biggest amount first. */
    @Query("SELECT oi.particular, SUM(oi.quantity), SUM(COALESCE(oi.actualAmount, 0)) FROM OrderItem oi JOIN oi.order o "
            + "WHERE o.date BETWEEN :startDate AND :endDate GROUP BY oi.particular "
            + "ORDER BY SUM(COALESCE(oi.actualAmount, 0)) DESC, oi.particular")
    List<Object[]> findItemTotals(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("SELECT new com.example.billing.dto.ItemMovement(o.date, oi.particular, SUM(oi.quantity), "
            + "SUM(CASE WHEN oi.quantity < oi.pendingQty THEN oi.quantity ELSE oi.pendingQty END)) "
            + "FROM OrderItem oi JOIN oi.order o WHERE o.date BETWEEN :startDate AND :endDate "
            + "GROUP BY o.date, oi.particular")
    List<ItemMovement> findItemMovements(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
}
