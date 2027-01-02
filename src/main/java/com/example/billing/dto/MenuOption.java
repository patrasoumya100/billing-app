package com.example.billing.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * A variation (Half, Full) or an add-on (Extra cheese) of a menu item, typed as "Half:60, Full:100".
 * "Box:200/6" is a variation that takes 6 from the item's stock; without it one is taken.
 */
public record MenuOption(String name, BigDecimal price, int takes) {

    public MenuOption(String name, BigDecimal price) {
        this(name, price, 1);
    }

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
            int takes = 1;
            try {
                String[] value = pair[pair.length - 1].split("/", -1);
                price = new BigDecimal(value[0].trim()).setScale(2, RoundingMode.UNNECESSARY);
                if (value.length > 1) {
                    takes = value.length == 2 ? Integer.parseInt(value[1].trim()) : 0;
                }
            } catch (ArithmeticException | NumberFormatException e) {
                throw new IllegalArgumentException(part.trim());
            }
            if (name.isEmpty() || name.length() > 30 || takes < 1 || takes > 100_000 || price.signum() < 0
                    || price.compareTo(new BigDecimal("100000")) > 0 || !names.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(part.trim());
            }
            options.add(new MenuOption(name, price, takes));
        }
        return options;
    }

    public static String text(List<MenuOption> options) {
        return options.isEmpty() ? null : String.join(", ", options.stream()
                .map(o -> o.name() + ":" + o.price().stripTrailingZeros().toPlainString() + (o.takes() > 1 ? "/" + o.takes() : ""))
                .toList());
    }
}
