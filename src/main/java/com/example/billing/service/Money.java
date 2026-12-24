package com.example.billing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** A typed amount of rupees. */
final class Money {

    private static final BigDecimal MOST = new BigDecimal("10000000");

    private Money() {
    }

    /** Zero or more, with at most two decimals; otherwise the message is thrown. */
    static BigDecimal read(String typed, String message) {
        try {
            BigDecimal value = new BigDecimal(typed.trim()).setScale(2, RoundingMode.UNNECESSARY);
            if (value.signum() >= 0 && value.compareTo(MOST) <= 0) {
                return value;
            }
        } catch (ArithmeticException | NumberFormatException e) {
            // the message below says what to type
        }
        throw new InvalidCashException(message);
    }
}
