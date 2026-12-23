package com.example.billing.service;

import com.example.billing.dto.CafeSales;
import com.example.billing.dto.CafeTax;
import com.example.billing.dto.CafeTrends;
import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeBillItem;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.repository.CafeBillRepository;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.repository.CafeRemovalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;

/** The café's bills and sales over a period. */
@Service
@Transactional(readOnly = true)
public class CafeReportService {

    /** A longer period is shown month by month. */
    private static final int LONGEST_BY_DAY = 62;

    private final CafeBillRepository billRepository;
    private final CafeRemovalRepository removalRepository;
    private final CafeBillService billService;
    private final CafeMenuItemRepository menuRepository;

    public CafeReportService(CafeBillRepository billRepository, CafeRemovalRepository removalRepository,
                             CafeBillService billService, CafeMenuItemRepository menuRepository) {
        this.menuRepository = menuRepository;
        this.billRepository = billRepository;
        this.removalRepository = removalRepository;
        this.billService = billService;
    }

    public List<CafeBill> billsOn(LocalDate date) {
        return billRepository.findBetween(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    public CafeSales sales(LocalDate from, LocalDate to) {
        List<CafeBill> all = billRepository.findBetween(from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        List<CafeBill> paid = all.stream().filter(CafeBill::isPaid).toList();

        Map<String, BigDecimal> byPayment = new LinkedHashMap<>();
        CafeBillService.PAYMENTS.forEach(way -> byPayment.put(way, BigDecimal.ZERO));
        Map<String, CafeSales.ItemSold> items = new TreeMap<>();
        Map<BigDecimal, CafeTax> taxes = new TreeMap<>();
        for (CafeBill bill : paid) {
            byPayment.merge(bill.getPayment(), bill.getTotal(), BigDecimal::add);
            for (CafeBillItem line : bill.getItems()) {
                items.merge(line.getName(), new CafeSales.ItemSold(line.getName(), line.getQuantity(), line.getAmount()),
                        (a, b) -> new CafeSales.ItemSold(a.name(), a.quantity() + b.quantity(), a.amount().add(b.amount())));
            }
            // added up bill by bill, so the report agrees with the invoices
            billService.taxes(bill).forEach(tax -> taxes.merge(tax.halfRate(), tax, (a, b) -> new CafeTax(
                    a.halfRate(), a.taxable().add(b.taxable()), a.cgst().add(b.cgst()), a.sgst().add(b.sgst()))));
        }
        return new CafeSales(paid.size(),
                paid.stream().map(CafeBill::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add),
                byPayment,
                items.values().stream().sorted(Comparator.comparing(CafeSales.ItemSold::amount).reversed()).toList(),
                List.copyOf(taxes.values()),
                (int) all.stream().filter(CafeBill::isCancelled).count(),
                removalRepository.findByRemovedAtBetweenOrderById(from.atStartOfDay(), to.plusDays(1).atStartOfDay()));
    }

    /** Best sellers, menu items nobody bought, and takings by day and by hour, from paid bills. */
    public CafeTrends trends(LocalDate from, LocalDate to) {
        CafeSales sales = sales(from, to);
        List<CafeBill> paid = billRepository.findBetween(from.atStartOfDay(), to.plusDays(1).atStartOfDay())
                .stream().filter(CafeBill::isPaid).toList();

        int mostSold = sales.items().stream().mapToInt(CafeSales.ItemSold::quantity).max().orElse(0);
        List<CafeTrends.Bar> items = sales.items().stream()
                .sorted(Comparator.comparingInt(CafeSales.ItemSold::quantity).reversed())
                .map(item -> new CafeTrends.Bar(item.name(), item.name(), item.quantity(), item.amount(),
                        item.quantity() * 100 / mostSold))
                .toList();

        Set<String> sold = new HashSet<>();
        sales.items().forEach(item -> sold.add(item.name()));
        List<String> notSold = menuRepository.findAll().stream().map(CafeMenuItem::getName)
                .filter(name -> !sold.contains(name)).sorted().toList();

        boolean byMonth = ChronoUnit.DAYS.between(from, to) >= LONGEST_BY_DAY;
        Function<LocalDate, String> bucket = day -> byMonth ? YearMonth.from(day).toString() : day.toString();
        Map<String, List<CafeBill>> periods = new LinkedHashMap<>();
        from.datesUntil(to.plusDays(1)).forEach(day -> periods.putIfAbsent(bucket.apply(day), new ArrayList<>()));
        Map<String, List<CafeBill>> hours = new TreeMap<>();
        for (CafeBill bill : paid) {
            periods.get(bucket.apply(bill.getPaidAt().toLocalDate())).add(bill);
            // when the guests arrived, not when they paid
            hours.computeIfAbsent(String.format("%02d:00", bill.getOpenedAt().getHour()), hour -> new ArrayList<>())
                    .add(bill);
        }
        // many days have less room for each label
        DateTimeFormatter name = DateTimeFormatter.ofPattern(
                byMonth ? "MMM yy" : periods.size() > 14 ? "d/M" : "d MMM", Locale.ENGLISH);
        Function<String, String> label = key -> byMonth
                ? YearMonth.parse(key).format(name) : LocalDate.parse(key).format(name);

        return new CafeTrends(sales.total(), sales.bills(), items, notSold,
                byMonth, bars(periods, true, label), bars(hours, false, key -> key));
    }

    /** One bar per entry, sized by takings or by the number of bills. */
    private static List<CafeTrends.Bar> bars(Map<String, List<CafeBill>> groups, boolean byAmount,
                                             Function<String, String> name) {
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        groups.forEach((key, bills) -> amounts.put(key,
                bills.stream().map(CafeBill::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add)));
        double most = byAmount
                ? amounts.values().stream().mapToDouble(BigDecimal::doubleValue).max().orElse(0)
                : groups.values().stream().mapToInt(List::size).max().orElse(0);
        return groups.entrySet().stream().map(group -> {
            BigDecimal amount = amounts.get(group.getKey());
            int count = group.getValue().size();
            double size = byAmount ? amount.doubleValue() : count;
            return new CafeTrends.Bar(group.getKey(), name.apply(group.getKey()), count, amount, most == 0 ? 0 : (int) Math.round(size * 100 / most));
        }).toList();
    }
}
