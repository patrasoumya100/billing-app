package com.example.billing.service;

import java.math.BigDecimal;

/** The parcel charge as typed in a Setup: empty or 0 switches it off. */
final class ParcelCharge {

    private static final String MESSAGE = "Enter the parcel charge in rupees, up to 1000, or leave it empty.";

    private ParcelCharge() {
    }

    static BigDecimal read(String typed) {
        if (typed.isBlank()) {
            return null;
        }
        BigDecimal charge = Money.read(typed, MESSAGE);
        if (charge.compareTo(new BigDecimal("1000")) > 0) {
            throw new InvalidCashException(MESSAGE);
        }
        return charge.signum() == 0 ? null : charge;
    }
}
