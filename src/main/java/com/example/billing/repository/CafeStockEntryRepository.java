package com.example.billing.repository;

import com.example.billing.model.CafeStockEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface CafeStockEntryRepository extends JpaRepository<CafeStockEntry, Long> {

    boolean existsByMenuItemId(Long menuItemId);

    List<CafeStockEntry> findByRecordedAtBeforeOrderByRecordedAt(LocalDateTime before);

    List<CafeStockEntry> findByRecordedAtGreaterThanEqualAndRecordedAtLessThan(LocalDateTime from, LocalDateTime before);
}
