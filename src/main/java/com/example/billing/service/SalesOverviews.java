package com.example.billing.service;

import com.example.billing.dto.SalesOverview;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.function.Function;

/** Builds the summary cards and donut charts of the Trending page. Used by the café and snacks. */
final class SalesOverviews {

    /** A chart with more parts than this shows the smallest together. */
    private static final List<String> COLOURS = List.of("#c8332b", "#4f46e5", "#15803d", "#d97706", "#0891b2", "#64748b");

    /** A paid bill: what was paid by each way, how it was ordered, and its lines' amounts by category. */
    record Sale(BigDecimal total, BigDecimal parcel, Map<String, BigDecimal> paidBy, String orderType,
                Map<String, BigDecimal> categories) {
    }

    private SalesOverviews() {
    }

    static SalesOverview of(List<Sale> now, List<Sale> before) {
        List<SalesOverview.Card> cards = List.of(
                card("Sales", total(now), total(before), true),
                card("Bills", BigDecimal.valueOf(now.size()), BigDecimal.valueOf(before.size()), false),
                card("Average bill", average(now), average(before), true));
        List<SalesOverview.Chart> charts = List.of(
                chart("Payment", "How the money was paid.", sum(now, Sale::paidBy)),
                chart("Order type", "Where the orders came from.",
                        sum(now, sale -> Map.of(sale.orderType(), sale.total()))),
                chart("Category", "Which kinds of item brought the money, after discounts.",
                        sum(now, SalesOverviews::shares)));
        return new SalesOverview(cards, charts);
    }

    /** A bill's discount is spread over its lines, so the categories add up to what was paid. */
    private static Map<String, BigDecimal> shares(Sale sale) {
        BigDecimal subtotal = sale.categories().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, BigDecimal> shares = new LinkedHashMap<>();
        if (sale.categories().isEmpty() && sale.total().signum() > 0) {
            shares.put("Items pending", sale.total()); // an online order with only its amount so far
        }
        if (subtotal.signum() > 0) {
            sale.categories().forEach((category, amount) -> shares.put(category,
                    amount.multiply(sale.total().subtract(sale.parcel())).divide(subtotal, 4, RoundingMode.HALF_UP)));
        }
        if (sale.parcel().signum() > 0) {
            shares.put("Parcel charge", sale.parcel());
        }
        return shares;
    }

    private static Map<String, BigDecimal> sum(List<Sale> sales, Function<Sale, Map<String, BigDecimal>> parts) {
        Map<String, BigDecimal> sums = new TreeMap<>();
        sales.forEach(sale -> parts.apply(sale).forEach((key, amount) -> sums.merge(key, amount, BigDecimal::add)));
        return sums;
    }

    static SalesOverview.Chart chart(String title, String hint, Map<String, BigDecimal> sums) {
        List<Map.Entry<String, BigDecimal>> parts = new ArrayList<>(sums.entrySet().stream()
                .filter(part -> part.getValue().signum() > 0)
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .toList());
        if (parts.size() > COLOURS.size()) {
            List<Map.Entry<String, BigDecimal>> small = parts.subList(COLOURS.size() - 1, parts.size());
            BigDecimal rest = small.stream().map(Map.Entry::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
            small.clear();
            parts.add(Map.entry("All others", rest));
        }
        double all = parts.stream().mapToDouble(part -> part.getValue().doubleValue()).sum();
        List<SalesOverview.Slice> slices = new ArrayList<>();
        StringJoiner ring = new StringJoiner(", ", "conic-gradient(", ")");
        double done = 0;
        for (int i = 0; i < parts.size(); i++) {
            String colour = COLOURS.get(i);
            double share = parts.get(i).getValue().doubleValue() * 100 / all;
            ring.add(String.format(Locale.ROOT, "%s %.2f%% %.2f%%", colour, done, done + share));
            done += share;
            slices.add(new SalesOverview.Slice(parts.get(i).getKey(), parts.get(i).getValue(),
                    share < 0.5 ? "<1%" : Math.round(share) + "%", colour));
        }
        return new SalesOverview.Chart(title, hint, slices, ring.toString());
    }

    private static BigDecimal total(List<Sale> sales) {
        return sales.stream().map(Sale::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal average(List<Sale> sales) {
        return sales.isEmpty() ? BigDecimal.ZERO
                : total(sales).divide(BigDecimal.valueOf(sales.size()), 2, RoundingMode.HALF_UP);
    }

    static SalesOverview.Card card(String label, BigDecimal now, BigDecimal before, boolean money) {
        Integer change = before.signum() == 0 ? null
                : now.subtract(before).multiply(BigDecimal.valueOf(100)).divide(before, 0, RoundingMode.HALF_UP).intValue();
        return new SalesOverview.Card(label, now, money, change);
    }
}
