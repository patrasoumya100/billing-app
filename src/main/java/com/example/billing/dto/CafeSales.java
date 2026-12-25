package com.example.billing.dto;

import com.example.billing.model.CafeRemoval;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Café takings between two dates. Only paid bills count. */
public record CafeSales(int bills, BigDecimal total, Map<String, BigDecimal> byPayment, List<ItemSold> items,
                        List<CafeTax> taxes, int cancelled, List<CafeRemoval> removals, BigDecimal discounts,
                        BigDecimal parcels) {

    public record ItemSold(String name, int quantity, BigDecimal amount) {
    }
}
