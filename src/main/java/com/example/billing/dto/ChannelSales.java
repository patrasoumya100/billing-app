package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.IntFunction;

/** What sold at the counter and on each online partner: for each item, how much and for how much. */
public record ChannelSales(List<String> channels, List<Row> rows) {

    public static final String COUNTER = "Counter";

    /** One line of a paid bill; {@code shown} writes a quantity of this item, as pieces or as a weight. */
    public record Line(String channel, String item, int quantity, BigDecimal amount, IntFunction<String> shown) {
    }

    /** {@code cells} are in the order of the channels. */
    public record Row(String item, List<String> cells) {
    }

    private record Sum(int quantity, BigDecimal amount) {
        Sum add(Sum other) {
            return new Sum(quantity + other.quantity, amount.add(other.amount));
        }
    }

    /** Empty when nothing was sold online, so a shop without partners sees no table. */
    public static ChannelSales of(List<Line> lines) {
        Set<String> online = new TreeSet<>();
        lines.stream().map(Line::channel).filter(channel -> !COUNTER.equals(channel)).forEach(online::add);
        if (online.isEmpty()) {
            return new ChannelSales(List.of(), List.of());
        }
        List<String> channels = new ArrayList<>(List.of(COUNTER));
        channels.addAll(online);
        Map<String, Map<String, Sum>> items = new TreeMap<>();
        Map<String, IntFunction<String>> shown = new HashMap<>();
        for (Line line : lines) {
            items.computeIfAbsent(line.item(), name -> new HashMap<>())
                    .merge(line.channel(), new Sum(line.quantity(), line.amount()), Sum::add);
            shown.put(line.item(), line.shown());
        }
        return new ChannelSales(channels, items.entrySet().stream().map(item -> new Row(item.getKey(),
                channels.stream().map(channel -> {
                    Sum sum = item.getValue().get(channel);
                    return sum == null ? "-" : shown.get(item.getKey()).apply(sum.quantity()) + " · ₹" + sum.amount();
                }).toList())).toList());
    }
}
