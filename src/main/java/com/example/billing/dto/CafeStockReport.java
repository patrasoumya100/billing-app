package com.example.billing.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Café stock over a period: for each item in all, and day by day with the latest day first. */
public record CafeStockReport(List<Row> items, Row total, List<Row> days, List<Correction> corrections) {

    /** A correction of the count, or a receipt or wastage entered with a note: what it did, and who did it. */
    public record Correction(LocalDateTime at, String item, String type, int before, int after, String by,
                             String note) {
        public int difference() { return after - before; }
        public String kind() {
            return "WASTED".equals(type) ? "Wasted" : "RECEIVED".equals(type) ? "Received" : "Correction";
        }
    }

    /** {@code date} is only set on a day's row. Opening plus received, less sold and wasted, plus corrected, is closing. */
    public record Row(LocalDate date, String item, int opening, int received, int sold, int wasted, int corrected,
                      int closing) {
    }
}
