package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.List;

/** The headline figures of a period against the one before it, and where the money came from. */
public record SalesOverview(List<Card> cards, List<Chart> charts) {

    /** {@code change} is the percentage up or down on the period before; null when that had nothing. */
    public record Card(String label, BigDecimal value, boolean money, Integer change) {
    }

    /** A donut chart. {@code ring} is its CSS conic-gradient. */
    public record Chart(String title, String hint, List<Slice> slices, String ring) {
    }

    public record Slice(String label, BigDecimal amount, String share, String colour) {
    }
}
