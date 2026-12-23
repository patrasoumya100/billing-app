package com.example.billing.repository;

import com.example.billing.model.StockCount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface StockCountRepository extends JpaRepository<StockCount, Long> {

    List<StockCount> findByCountDateLessThanEqualOrderByCountDate(LocalDate date);

    Optional<StockCount> findFirstByItemNameAndCountDate(String itemName, LocalDate countDate);

    List<StockCount> findByCountDateBetween(LocalDate startDate, LocalDate endDate);

    @Modifying
    @Query("UPDATE StockCount s SET s.itemName = :newName WHERE s.itemName = :oldName")
    void renameItem(@Param("oldName") String oldName, @Param("newName") String newName);
}
