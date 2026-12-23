package com.example.billing.repository;

import com.example.billing.model.DailyTotal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface DailyTotalRepository extends JpaRepository<DailyTotal, Long> {

    List<DailyTotal> findByOrderDate(LocalDate orderDate);

    List<DailyTotal> findByOrderDateBetween(LocalDate startDate, LocalDate endDate);

    @Modifying
    @Query("UPDATE DailyTotal d SET d.itemName = :newName WHERE d.itemName = :oldName")
    void renameItem(@Param("oldName") String oldName, @Param("newName") String newName);
}
