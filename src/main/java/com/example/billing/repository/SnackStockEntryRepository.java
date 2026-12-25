package com.example.billing.repository;

import com.example.billing.model.SnackStockEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface SnackStockEntryRepository extends JpaRepository<SnackStockEntry, Long> {

    List<SnackStockEntry> findByRecordedAtBeforeOrderByRecordedAt(LocalDateTime before);

    List<SnackStockEntry> findByRecordedAtGreaterThanEqualAndRecordedAtLessThan(LocalDateTime from, LocalDateTime before);

    boolean existsByItemId(Long itemId);

    boolean existsByItemIdAndType(Long itemId, String type);

    void deleteByItemId(Long itemId);
}
