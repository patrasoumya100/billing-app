package com.example.billing.dto;

import java.time.LocalDate;
import java.util.List;

/** Café stock over a period: for each item in all, and day by day with the latest day first. */
public record CafeStockReport(List<Row> items, Row total, List<Row> days) {

    /** {@code date} is only set on a day's row. Opening plus received, less sold and wasted, is closing. */
    public record Row(LocalDate date, String item, int opening, int received, int sold, int wasted, int closing) {
    }
}
