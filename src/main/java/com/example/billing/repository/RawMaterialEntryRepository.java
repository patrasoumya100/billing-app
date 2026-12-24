package com.example.billing.repository;

import com.example.billing.model.RawMaterialEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface RawMaterialEntryRepository extends JpaRepository<RawMaterialEntry, Long> {

    List<RawMaterialEntry> findByEntryDateLessThanEqual(LocalDate date);

    List<RawMaterialEntry> findByEntryDateBetween(LocalDate from, LocalDate to);

    List<RawMaterialEntry> findByBatchId(Long batchId);

    boolean existsByMaterialId(Long materialId);
}
