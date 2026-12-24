package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What sells in the café, and when. The timeline has one bar a day, or one a month for a long period.
 * Bar lengths are percentages of the largest one.
 */
public record CafeTrends(BigDecimal total, int bills, List<Bar> items, List<String> notSold,
                         boolean byMonth, List<Bar> timeline, List<Bar> hours, List<Buyer> buyers,
                         SalesOverview overview) {

    /** A customer known by phone number: how often they came and what they spent in the period. */
    public record Buyer(String phone, String name, int visits, BigDecimal amount, java.time.LocalDate lastVisit) {
    }

    /** {@code key} is the date or month, for the link behind the bar. */
    public record Bar(String key, String label, int count, BigDecimal amount, int percent) {
    }
}
