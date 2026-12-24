package com.example.billing.service;

/** The Status filter of a list of bills: all, paid, open, cancelled, or one way of paying. */
public final class BillStatus {

    private BillStatus() {
    }

    public static boolean matches(String wanted, boolean paid, boolean cancelled, String payment) {
        return switch (wanted) {
            case "" -> true;
            case "paid" -> paid;
            case "cancelled" -> cancelled;
            case "open" -> !paid && !cancelled;
            default -> paid && wanted.equals(payment);
        };
    }
}
