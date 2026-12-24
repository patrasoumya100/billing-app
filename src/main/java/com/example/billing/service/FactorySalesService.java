package com.example.billing.service;

import com.example.billing.dto.FactorySales;
import com.example.billing.dto.SalesOverview;
import com.example.billing.model.Order;
import com.example.billing.repository.OrderItemRepository;
import com.example.billing.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;

/** What the factory billed and collected, and who still owes. */
@Service
@Transactional(readOnly = true)
public class FactorySalesService {

    /** A longer period is charted month by month. */
    private static final int LONGEST_BY_DAY = 62;

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;

    public FactorySalesService(OrderRepository orderRepository, OrderItemRepository orderItemRepository) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
    }

    public FactorySales.Summary summary(LocalDate from, LocalDate to) {
        List<Order> orders = orderRepository.findByDateBetween(from, to);
        List<FactorySales.Due> dues = dues();
        BigDecimal totalDue = sum(dues, FactorySales.Due::balance);

        List<SalesOverview.Card> cards = new ArrayList<>(cards(from, to));
        cards.add(2, new SalesOverview.Card("Balance due", totalDue, true, null));

        Map<String, BigDecimal> customers = new TreeMap<>();
        orders.forEach(order -> customers.merge(String.valueOf(order.getName()), amount(order), BigDecimal::add));
        Map<String, BigDecimal> items = new TreeMap<>();
        items(from, to).forEach(item -> items.put(item.name(), item.amount()));
        List<SalesOverview.Chart> charts = List.of(
                SalesOverviews.chart("Top customers", "By amount billed.", customers),
                SalesOverviews.chart("Top items", "By amount billed.", items));

        boolean byMonth = ChronoUnit.DAYS.between(from, to) >= LONGEST_BY_DAY;
        return new FactorySales.Summary(new SalesOverview(cards, charts), timeline(orders, from, to, byMonth),
                byMonth, dues, totalDue);
    }

    /** Billed, collected, bills and average a day, each against the period before. */
    public List<SalesOverview.Card> cards(LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        LocalDate beforeFrom;
        LocalDate beforeTo;
        // the 1st to today is compared with the same days of the month before
        if (from.getDayOfMonth() == 1 && YearMonth.from(from).equals(YearMonth.from(to))) {
            beforeFrom = from.minusMonths(1);
            beforeTo = to.equals(to.withDayOfMonth(to.lengthOfMonth()))
                    ? beforeFrom.withDayOfMonth(beforeFrom.lengthOfMonth()) : to.minusMonths(1);
        } else {
            beforeFrom = from.minusDays(days);
            beforeTo = from.minusDays(1);
        }
        List<Order> now = orderRepository.findByDateBetween(from, to);
        List<Order> before = orderRepository.findByDateBetween(beforeFrom, beforeTo);
        long daysBefore = ChronoUnit.DAYS.between(beforeFrom, beforeTo) + 1;
        return List.of(
                SalesOverviews.card("Billed", sum(now, FactorySalesService::amount),
                        sum(before, FactorySalesService::amount), true),
                SalesOverviews.card("Collected", sum(now, FactorySalesService::paid),
                        sum(before, FactorySalesService::paid), true),
                SalesOverviews.card("Bills", BigDecimal.valueOf(bills(now)), BigDecimal.valueOf(bills(before)), false),
                SalesOverviews.card("Average sales per day", perDay(sum(now, FactorySalesService::amount), days),
                        perDay(sum(before, FactorySalesService::amount), daysBefore), true));
    }

    /** Everyone billed or paying in the dates, the biggest buyer first. */
    public List<FactorySales.CustomerRow> customers(LocalDate from, LocalDate to) {
        long days = Math.max(1, ChronoUnit.DAYS.between(from, to) + 1);
        Map<String, BigDecimal> balances = balances();
        Map<String, List<Order>> byName = new TreeMap<>();
        orderRepository.findByDateBetween(from, to).forEach(order ->
                byName.computeIfAbsent(String.valueOf(order.getName()), name -> new ArrayList<>()).add(order));
        return byName.entrySet().stream().map(entry -> {
                    List<Order> orders = entry.getValue();
                    BigDecimal billed = sum(orders, FactorySalesService::amount);
                    return new FactorySales.CustomerRow(entry.getKey(), bills(orders), billed,
                            sum(orders, FactorySalesService::paid),
                            balances.getOrDefault(entry.getKey(), BigDecimal.ZERO), perDay(billed, days),
                            orders.stream().filter(order -> order.getTotalItems() > 0).map(Order::getDate)
                                    .max(Comparator.naturalOrder()).orElse(null));
                })
                // an entry that only set a balance is neither a sale nor money received
                .filter(row -> row.billed().signum() > 0 || row.paid().signum() > 0)
                .sorted(Comparator.comparing(FactorySales.CustomerRow::billed).reversed()
                        .thenComparing(FactorySales.CustomerRow::name))
                .toList();
    }

    public List<FactorySales.ItemRow> items(LocalDate from, LocalDate to) {
        List<Object[]> rows = orderItemRepository.findItemTotals(from, to);
        BigDecimal all = sum(rows, row -> (BigDecimal) row[2]);
        return rows.stream().map(row -> {
            BigDecimal amount = (BigDecimal) row[2];
            String share = all.signum() == 0 ? "0%"
                    : amount.multiply(BigDecimal.valueOf(100)).divide(all, 1, RoundingMode.HALF_UP) + "%";
            return new FactorySales.ItemRow((String) row[0], ((Number) row[1]).longValue(), amount, share);
        }).toList();
    }

    /** Customers who owe money now, the most first. */
    public List<FactorySales.Due> dues() {
        Map<String, LocalDate> bills = dates(orderRepository.findLastBillDates());
        Map<String, LocalDate> payments = dates(orderRepository.findLastPaymentDates());
        return balances().entrySet().stream()
                .filter(entry -> entry.getValue().signum() > 0)
                .map(entry -> new FactorySales.Due(entry.getKey(), entry.getValue(), bills.get(entry.getKey()),
                        payments.get(entry.getKey())))
                .sorted(Comparator.comparing(FactorySales.Due::balance).reversed()
                        .thenComparing(FactorySales.Due::name))
                .toList();
    }

    private Map<String, BigDecimal> balances() {
        Map<String, BigDecimal> balances = new TreeMap<>();
        orderRepository.findLatestPerCustomer().forEach(order -> balances.put(String.valueOf(order.getName()),
                order.getOldDue() != null ? order.getOldDue() : BigDecimal.ZERO));
        return balances;
    }

    private static List<FactorySales.Period> timeline(List<Order> orders, LocalDate from, LocalDate to,
                                                      boolean byMonth) {
        Function<LocalDate, LocalDate> bucket = day -> byMonth ? day.withDayOfMonth(1) : day;
        Map<LocalDate, List<Order>> periods = new LinkedHashMap<>();
        from.datesUntil(to.plusDays(1)).forEach(day -> periods.putIfAbsent(bucket.apply(day), new ArrayList<>()));
        orders.forEach(order -> periods.get(bucket.apply(order.getDate())).add(order));
        double most = periods.values().stream()
                .mapToDouble(list -> Math.max(sum(list, FactorySalesService::amount).doubleValue(),
                        sum(list, FactorySalesService::paid).doubleValue()))
                .max().orElse(0);
        DateTimeFormatter name = DateTimeFormatter.ofPattern(byMonth ? "MMM yy" : "d/M", Locale.ENGLISH);
        return periods.entrySet().stream().map(period -> {
            BigDecimal billed = sum(period.getValue(), FactorySalesService::amount);
            BigDecimal collected = sum(period.getValue(), FactorySalesService::paid);
            return new FactorySales.Period(period.getKey().format(name), billed, collected,
                    most == 0 ? 0 : (int) Math.round(billed.doubleValue() * 100 / most),
                    most == 0 ? 0 : (int) Math.round(collected.doubleValue() * 100 / most));
        }).toList();
    }

    private static Map<String, LocalDate> dates(List<Object[]> rows) {
        Map<String, LocalDate> dates = new HashMap<>();
        rows.forEach(row -> dates.put(String.valueOf(row[0]), (LocalDate) row[1]));
        return dates;
    }

    private static <T> BigDecimal sum(List<T> list, Function<T, BigDecimal> value) {
        return list.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal amount(Order order) {
        return order.getTotalAmount() != null ? order.getTotalAmount() : BigDecimal.ZERO;
    }

    private static BigDecimal paid(Order order) {
        return order.getPaid() != null ? order.getPaid() : BigDecimal.ZERO;
    }

    private static int bills(List<Order> orders) {
        return (int) orders.stream().filter(order -> order.getTotalItems() > 0).count();
    }

    /** Over every day of the dates, as the customer report has always worked it out. */
    private static BigDecimal perDay(BigDecimal amount, long days) {
        return amount.divide(BigDecimal.valueOf(days), 2, RoundingMode.UP);
    }
}
