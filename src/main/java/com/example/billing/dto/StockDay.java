package com.example.billing.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** One material on one day: what was received, what it cost, what was issued and wasted. The cost is null without a price. */
public record StockDay(LocalDate date, Long materialId, String material, String unit, BigDecimal came,
                       BigDecimal cost, BigDecimal issued, BigDecimal spoiled) {

    /** Per unit; an average when the day had purchases at different prices. */
    public BigDecimal price() {
        return cost == null || came.signum() == 0 ? null : cost.divide(came, 2, RoundingMode.HALF_UP);
    }
}
