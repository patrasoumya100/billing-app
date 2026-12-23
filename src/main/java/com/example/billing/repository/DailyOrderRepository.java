package com.example.billing.repository;

import com.example.billing.model.DailyOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface DailyOrderRepository extends JpaRepository<DailyOrder, Long> {

    List<DailyOrder> findByOrderDate(LocalDate orderDate);

    List<DailyOrder> findByCustomerNameAndOrderDate(String customerName, LocalDate orderDate);

    List<DailyOrder> findByOrderDateBetween(LocalDate startDate, LocalDate endDate);

    @Modifying
    @Query("UPDATE DailyOrder d SET d.customerName = :newName WHERE d.customerName = :oldName")
    void renameCustomer(@Param("oldName") String oldName, @Param("newName") String newName);

    @Modifying
    @Query("UPDATE DailyOrder d SET d.itemName = :newName WHERE d.itemName = :oldName")
    void renameItem(@Param("oldName") String oldName, @Param("newName") String newName);
}
