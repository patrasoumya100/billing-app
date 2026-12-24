package com.example.billing.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/** The GST inside the prices of one rate: CGST and SGST are each half of it. Used by the café and snacks. */
public record CafeTax(BigDecimal halfRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst) {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** The tax already inside amounts that include it, keyed by GST rate. */
    public static List<CafeTax> inside(Map<BigDecimal, BigDecimal> amountsByRate) {
        return amountsByRate.entrySet().stream()
                .filter(entry -> entry.getKey().signum() > 0)
                .map(entry -> {
                    BigDecimal rate = entry.getKey();
                    BigDecimal amount = entry.getValue().setScale(2, RoundingMode.HALF_UP);
                    BigDecimal half = amount.multiply(rate).divide(
                            HUNDRED.add(rate).multiply(BigDecimal.valueOf(2)), 2, RoundingMode.HALF_UP);
                    return new CafeTax(rate.divide(BigDecimal.valueOf(2)).stripTrailingZeros(),
                            amount.subtract(half).subtract(half), half, half);
                })
                .toList();
    }
}
