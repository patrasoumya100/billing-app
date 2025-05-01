package com.example.billing.repository;

import com.example.billing.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {
    @Query("SELECT o.oldDue from Order o where o.name = :name order by o.id desc limit 1")
    Double findOldDueByCustomerName(@Param("name") String name);

    @Query("SELECT o FROM Order o WHERE o.name = :name AND o.date = :orderDate")
    List<Order> findOrdersByNameAndDate(@Param("name") String name, @Param("orderDate") LocalDate orderDate);
}
