package com.example.billing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The figures of the factory's Sales screens. */
public final class FactorySales {

    private FactorySales() {
    }

    /** {@code balance} is what the customer owes now; the rest is within the dates. */
    public record CustomerRow(String name, int bills, BigDecimal billed, BigDecimal paid, BigDecimal balance,
                              BigDecimal average, LocalDate lastBill) {
    }

    public record ItemRow(String name, long quantity, BigDecimal amount, String share) {
    }

    /** A customer who owes money. */
    public record Due(String name, BigDecimal balance, LocalDate lastBill, LocalDate lastPayment) {
    }

    /** One day or month of the chart; the percentages are of its tallest bar. */
    public record Period(String label, BigDecimal billed, BigDecimal collected, int billedPercent,
                         int collectedPercent) {
    }

    public record Summary(SalesOverview overview, List<Period> timeline, boolean byMonth, List<Due> dues,
                          BigDecimal totalDue) {
    }
}
