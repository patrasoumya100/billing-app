package com.example.billing.dto;

import com.example.billing.model.ProductionBatch;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** One day's production, with each raw material's total for the day by its id. */
public record ProductionDay(LocalDate date, List<ProductionBatch> entries, Map<Long, BigDecimal> totals) {
}
