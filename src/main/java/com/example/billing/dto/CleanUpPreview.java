package com.example.billing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** What a clean up of the date range would delete, and which balances it would change. */
public record CleanUpPreview(LocalDate startDate, LocalDate endDate, int orders, BigDecimal totalAmount,
                             List<BalanceChange> balanceChanges, BigDecimal cafeAmount, BigDecimal snackAmount,
                             Map<CleanUpArea, Integer> records) {

    public record BalanceChange(String name, BigDecimal before, BigDecimal after) {
    }
}
