package com.example.billing.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** What is taken off a café or snacks bill: a percentage, or an amount in rupees. */
public record Discount(BigDecimal value, boolean percent) {

    public static final Discount NONE = new Discount(BigDecimal.ZERO, false);
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** As typed. What cannot be read becomes a negative value, which no bill accepts. */
    public static Discount of(String value, String type) {
        boolean percent = "percent".equals(type);
        if (value == null || value.isBlank()) {
            return NONE;
        }
        try {
            BigDecimal number = new BigDecimal(value.trim());
            return new Discount(number.scale() > 2 ? BigDecimal.ONE.negate() : number, percent);
        } catch (NumberFormatException e) {
            return new Discount(BigDecimal.ONE.negate(), percent);
        }
    }

    public boolean fits(BigDecimal subtotal) {
        return value.signum() >= 0 && value.compareTo(percent ? HUNDRED : subtotal) <= 0;
    }

    /** In rupees, never more than the bill; a bill corrected to less keeps only what it can. */
    public BigDecimal on(BigDecimal subtotal) {
        BigDecimal off = percent ? subtotal.multiply(value).divide(HUNDRED, 2, RoundingMode.HALF_UP) : value;
        return off.min(subtotal);
    }
}
