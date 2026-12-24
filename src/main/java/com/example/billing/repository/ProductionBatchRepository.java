package com.example.billing.repository;

import com.example.billing.model.ProductionBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ProductionBatchRepository extends JpaRepository<ProductionBatch, Long> {

    List<ProductionBatch> findByBatchDateBetweenOrderByBatchDateDescIdDesc(LocalDate from, LocalDate to);
}
