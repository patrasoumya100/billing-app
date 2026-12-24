package com.example.billing.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** A variation (Half, Full) or an add-on (Extra cheese) of a menu item, typed as "Half:60, Full:100". */
public record MenuOption(String name, BigDecimal price) {

    /** The options in the text. Throws IllegalArgumentException when it is not written that way. */
    public static List<MenuOption> parse(String text) {
        List<MenuOption> options = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (String part : (text == null ? "" : text).split(",")) {
            if (part.isBlank()) {
                continue;
            }
            String[] pair = part.split(":");
            String name = pair.length == 2 ? pair[0].trim() : "";
            BigDecimal price;
            try {
                price = new BigDecimal(pair[pair.length - 1].trim()).setScale(2, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException | NumberFormatException e) {
                throw new IllegalArgumentException(part.trim());
            }
            if (name.isEmpty() || name.length() > 30 || price.signum() < 0
                    || price.compareTo(new BigDecimal("100000")) > 0 || !names.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(part.trim());
            }
            options.add(new MenuOption(name, price));
        }
        return options;
    }

    public static String text(List<MenuOption> options) {
        return options.isEmpty() ? null : String.join(", ", options.stream()
                .map(o -> o.name() + ":" + o.price().stripTrailingZeros().toPlainString()).toList());
    }
}
