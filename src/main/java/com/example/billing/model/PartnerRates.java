package com.example.billing.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What an item costs on each online partner, where that differs from the shop's price. Kept on the item as
 * one line a partner: "partner|price|variations|add-ons", the last two as they are typed on the menu.
 */
public final class PartnerRates {

    /** Null or empty parts mean the shop's own price. */
    public record Rate(BigDecimal price, String variations, String addOns) {
        public boolean isEmpty() {
            return price == null && variations.isEmpty() && addOns.isEmpty();
        }
    }

    private static final Rate NONE = new Rate(null, "", "");

    private PartnerRates() {
    }

    public static Map<String, Rate> read(String stored) {
        Map<String, Rate> rates = new LinkedHashMap<>();
        for (String line : (stored == null ? "" : stored).split("\n")) {
            String[] part = line.split("\\|", -1);
            if (part.length == 4) {
                rates.put(part[0], new Rate(part[1].isEmpty() ? null : new BigDecimal(part[1]), part[2], part[3]));
            }
        }
        return rates;
    }

    /** The partner's rate; empty for the counter (null) and where none was entered. */
    public static Rate of(String stored, String partner) {
        return partner == null ? NONE : read(stored).getOrDefault(partner, NONE);
    }

    /** The stored text with this partner's rate replaced. An empty rate takes it out. */
    public static String with(String stored, String partner, Rate rate) {
        Map<String, Rate> rates = read(stored);
        if (rate.isEmpty()) {
            rates.remove(partner);
        } else {
            rates.put(partner, rate);
        }
        StringBuilder text = new StringBuilder();
        rates.forEach((name, one) -> text.append(name).append('|')
                .append(one.price() == null ? "" : one.price().toPlainString()).append('|')
                .append(one.variations()).append('|').append(one.addOns()).append('\n'));
        return text.isEmpty() ? null : text.toString();
    }

    /** A price as typed, or null when left empty. Throws IllegalArgumentException for anything else. */
    public static BigDecimal price(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            BigDecimal price = new BigDecimal(typed.trim()).setScale(2, RoundingMode.UNNECESSARY);
            if (price.signum() >= 0 && price.compareTo(new BigDecimal("100000")) <= 0) {
                return price;
            }
        } catch (NumberFormatException | ArithmeticException e) {
            // reported below
        }
        throw new IllegalArgumentException("Enter the partner price in rupees.");
    }

    /** A shop price with so many percent more, to the nearest rupee. */
    public static BigDecimal markUp(BigDecimal price, BigDecimal percent) {
        return markUp(price, percent, 0);
    }

    /** With so many decimals kept: a price for one gram or ml needs its paise. */
    public static BigDecimal markUp(BigDecimal price, BigDecimal percent, int decimals) {
        return price.multiply(BigDecimal.valueOf(100).add(percent))
                .divide(BigDecimal.valueOf(100), decimals, RoundingMode.HALF_UP).setScale(2);
    }
}
