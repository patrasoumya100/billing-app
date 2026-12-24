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
            // cash and another way are written "Cash|UPI"
            default -> paid && payment != null && java.util.Arrays.asList(payment.split("\\|")).contains(wanted);
        };
    }
}
