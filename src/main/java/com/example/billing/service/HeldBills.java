package com.example.billing.service;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.*;

/** Snacks bills set aside while the next customer is served. They last as long as the login does. */
public final class HeldBills {

    private static final int MOST = 20;

    private HeldBills() {
    }

    /**
     * @param customer what was typed for the customer, as the screen keeps it
     */
    public record Held(int no, LocalTime at, Map<Long, Integer> cart, Map<Long, BigDecimal> charges,
                       String customer, String partner) implements Serializable {
    }

    /** Sets the bill aside under the next free number. */
    public static Held hold(List<Held> held, Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String customer) {
        return hold(held, cart, charges, customer, null);
    }

    /** {@code partner} is whose prices the bill is at; null for the counter. */
    public static Held hold(List<Held> held, Map<Long, Integer> cart, Map<Long, BigDecimal> charges, String customer,
                            String partner) {
        if (cart.isEmpty()) {
            throw new InvalidSnackException("There is nothing on the bill to hold.");
        }
        if (held.size() >= MOST) {
            throw new InvalidSnackException("There are already " + MOST + " held bills. Finish one first.");
        }
        int no = held.stream().mapToInt(Held::no).max().orElse(0) + 1;
        Held one = new Held(no, LocalTime.now(), new LinkedHashMap<>(cart), new HashMap<>(charges), customer,
                partner);
        held.add(one);
        return one;
    }

    /** Takes a bill off the held ones, to carry on with it or to drop it. */
    public static Held take(List<Held> held, int no) {
        Held one = held.stream().filter(h -> h.no() == no).findFirst()
                .orElseThrow(() -> new InvalidSnackException("That held bill is no longer there."));
        held.remove(one);
        return one;
    }
}
