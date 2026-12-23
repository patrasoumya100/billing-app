package com.example.billing.dto;

import java.math.BigDecimal;

public record CustomerSales(String name, BigDecimal totalSales, BigDecimal averageSales) {

    /** Used by the repository query; the average is added by the report service. */
    public CustomerSales(String name, BigDecimal totalSales) {
        this(name, totalSales, null);
    }
}
