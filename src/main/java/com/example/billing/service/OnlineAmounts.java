package com.example.billing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * The amount of a Swiggy or Zomato order is what the partner shows, not the shop's prices. Its lines are
 * made to add up to exactly that.
 */
final class OnlineAmounts {

    private static final BigDecimal MOST = new BigDecimal("1000000");

    private OnlineAmounts() {
    }

    /** The order amount as typed, or null when left empty. */
    static BigDecimal read(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            BigDecimal amount = new BigDecimal(typed.trim()).setScale(2, RoundingMode.UNNECESSARY);
            if (amount.signum() > 0 && amount.compareTo(MOST) <= 0) {
                return amount;
            }
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below
        }
        throw new IllegalArgumentException("Enter the order amount in rupees.");
    }

    /**
     * What each line is charged. A typed amount is kept; the others share the rest by what they would cost
     * in the shop.
     */
    static List<BigDecimal> share(BigDecimal total, List<BigDecimal> shop, List<BigDecimal> typed) {
        BigDecimal rest = total, weight = BigDecimal.ZERO;
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < shop.size(); i++) {
            if (typed.get(i) != null) {
                rest = rest.subtract(typed.get(i));
            } else {
                open.add(i);
                weight = weight.add(shop.get(i));
            }
        }
        if (rest.signum() < 0) {
            throw new IllegalArgumentException("The items come to more than the order amount of ₹" + total + ".");
        }
        if (open.isEmpty() && rest.signum() != 0) {
            throw new IllegalArgumentException("₹" + rest + " of the order is not on any item. Leave one amount "
                    + "empty to take it.");
        }
        List<BigDecimal> amounts = new ArrayList<>(typed);
        BigDecimal left = rest;
        for (int n = 0; n < open.size(); n++) {
            int i = open.get(n);
            BigDecimal part = n == open.size() - 1 ? left : weight.signum() > 0
                    ? rest.multiply(shop.get(i)).divide(weight, 2, RoundingMode.DOWN)
                    : rest.divide(BigDecimal.valueOf(open.size()), 2, RoundingMode.DOWN);
            amounts.set(i, part.setScale(2, RoundingMode.HALF_UP));
            left = left.subtract(part);
        }
        return amounts;
    }
}
