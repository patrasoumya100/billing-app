package com.example.billing.model;

import java.math.BigDecimal;

/** A line as the printed bill shows it. */
public interface BillLine {
    String getName();
    String getQuantityText();
    String getRateText();
    BigDecimal getAmount();
}
