package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Profit and loss over a period, a column for each section and one for them all. */
public record ProfitLoss(List<Column> columns, Column total, List<String> expenseTypes, Integer change,
                         List<String> unpriced) {

    /** {@code gst} is the tax inside the sales, which is not the shop's to keep. */
    public record Column(String section, BigDecimal sales, BigDecimal gst, BigDecimal cost,
                         Map<String, BigDecimal> expenses) {

        public BigDecimal netSales() {
            return sales.subtract(gst);
        }

        public BigDecimal gross() {
            return netSales().subtract(cost);
        }

        public BigDecimal spent() {
            return expenses.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public BigDecimal profit() {
            return gross().subtract(spent());
        }
    }
}
