package com.example.billing.dto;

/** A line of the P.D page. {@code ordered} means the item has a D.O total for that date. */
public record ProductionRow(String item, int left, int order, int toMake, boolean ordered) {
}
