package com.example.billing.dto;

import java.math.BigDecimal;

/** One bar or grid cell. Percent is the value's size relative to the largest, 0 to 100. */
public record Bar(String label, BigDecimal value, int percent) {
}
