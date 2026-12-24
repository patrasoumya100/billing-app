package com.example.billing.service;

import com.example.billing.dto.CafeSales;
import com.example.billing.dto.CafeTrends;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;

/** Best sellers, items nobody bought, and takings by day and by hour. Used by the café and snacks. */
final class SalesTrends {

    /** A longer period is shown month by month. */
    private static final int LONGEST_BY_DAY = 62;

    /** A paid bill: when it was started and paid, and what it came to. */
    record Visit(LocalDateTime openedAt, LocalDateTime paidAt, BigDecimal total, String name, String phone) {
    }

    private SalesTrends() {
    }

    static CafeTrends of(CafeSales sales, List<String> menu, List<Visit> paid, LocalDate from, LocalDate to) {
        return of(sales, menu, paid, from, to, false);
    }

    /** {@code byValue} ranks the items by what they took instead of by how many. */
    static CafeTrends of(CafeSales sales, List<String> menu, List<Visit> paid, LocalDate from, LocalDate to,
                         boolean byValue) {
        Function<CafeSales.ItemSold, Double> weight = item ->
                byValue ? item.amount().doubleValue() : (double) item.quantity();
        double most = sales.items().stream().mapToDouble(weight::apply).max().orElse(0);
        List<CafeTrends.Bar> items = sales.items().stream()
                .sorted(Comparator.comparing(weight).reversed())
                .map(item -> new CafeTrends.Bar(item.name(), item.name(), item.quantity(), item.amount(),
                        most == 0 ? 0 : (int) (weight.apply(item) * 100 / most)))
                .toList();

        Set<String> sold = new HashSet<>();
        sales.items().forEach(item -> sold.add(item.name()));
        List<String> notSold = menu.stream().filter(name -> !sold.contains(name)).sorted().toList();

        boolean byMonth = ChronoUnit.DAYS.between(from, to) >= LONGEST_BY_DAY;
        Function<LocalDate, String> bucket = day -> byMonth ? YearMonth.from(day).toString() : day.toString();
        Map<String, List<Visit>> periods = new LinkedHashMap<>();
        from.datesUntil(to.plusDays(1)).forEach(day -> periods.putIfAbsent(bucket.apply(day), new ArrayList<>()));
        Map<String, List<Visit>> hours = new TreeMap<>();
        for (Visit visit : paid) {
            periods.get(bucket.apply(visit.paidAt().toLocalDate())).add(visit);
            // when the guests arrived, not when they paid
            hours.computeIfAbsent(String.format("%02d:00", visit.openedAt().getHour()), hour -> new ArrayList<>())
                    .add(visit);
        }
        // many days have less room for each label
        DateTimeFormatter name = DateTimeFormatter.ofPattern(
                byMonth ? "MMM yy" : periods.size() > 14 ? "d/M" : "d MMM", Locale.ENGLISH);
        Function<String, String> label = key -> byMonth
                ? YearMonth.parse(key).format(name) : LocalDate.parse(key).format(name);

        return new CafeTrends(sales.total(), sales.bills(), items, notSold,
                byMonth, bars(periods, true, label), bars(hours, false, key -> key), buyers(paid));
    }

    /** Those who gave a phone number, the biggest spender first. A name alone could be anyone's. */
    private static List<CafeTrends.Buyer> buyers(List<Visit> paid) {
        Map<String, List<Visit>> byPhone = new LinkedHashMap<>();
        paid.stream().filter(visit -> visit.phone() != null)
                .sorted(Comparator.comparing(Visit::paidAt))
                .forEach(visit -> byPhone.computeIfAbsent(visit.phone(), phone -> new ArrayList<>()).add(visit));
        return byPhone.entrySet().stream().map(one -> {
            List<Visit> visits = one.getValue();
            // the name they gave last
            String name = visits.stream().map(Visit::name).filter(Objects::nonNull).reduce((first, later) -> later)
                    .orElse(null);
            return new CafeTrends.Buyer(one.getKey(), name, visits.size(),
                    visits.stream().map(Visit::total).reduce(BigDecimal.ZERO, BigDecimal::add),
                    visits.get(visits.size() - 1).paidAt().toLocalDate());
        }).sorted(Comparator.comparing(CafeTrends.Buyer::amount).reversed()).toList();
    }

    /** One bar per entry, sized by takings or by the number of bills. */
    private static List<CafeTrends.Bar> bars(Map<String, List<Visit>> groups, boolean byAmount,
                                             Function<String, String> name) {
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        groups.forEach((key, visits) -> amounts.put(key,
                visits.stream().map(Visit::total).reduce(BigDecimal.ZERO, BigDecimal::add)));
        double most = byAmount
                ? amounts.values().stream().mapToDouble(BigDecimal::doubleValue).max().orElse(0)
                : groups.values().stream().mapToInt(List::size).max().orElse(0);
        return groups.entrySet().stream().map(group -> {
            BigDecimal amount = amounts.get(group.getKey());
            int count = group.getValue().size();
            double size = byAmount ? amount.doubleValue() : count;
            return new CafeTrends.Bar(group.getKey(), name.apply(group.getKey()), count, amount,
                    most == 0 ? 0 : (int) Math.round(size * 100 / most));
        }).toList();
    }
}
