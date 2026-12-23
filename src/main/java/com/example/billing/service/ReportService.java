package com.example.billing.service;

import com.example.billing.dto.Bar;
import com.example.billing.dto.CustomerItemSales;
import com.example.billing.dto.CustomerSales;
import com.example.billing.dto.ParticularSales;
import com.example.billing.dto.Series;
import com.example.billing.dto.Trends;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderItemRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
public class ReportService {

    private static final int MONTHS = 12;
    private static final int TOP = 10;
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH);

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;

    private final ParticularRepository particularRepository;

    private final CustomerRepository customerRepository;

    public ReportService(OrderRepository orderRepository, OrderItemRepository orderItemRepository,
                         ParticularRepository particularRepository,
                         CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
        this.particularRepository = particularRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
    }

    public List<CustomerSales> customerSales(LocalDate start, LocalDate end) {
        // Count both ends of the range, so a single day is 1
        long days = Math.max(1, ChronoUnit.DAYS.between(start, end) + 1);
        return orderRepository.findCustomerSalesBetweenDates(start, end).stream()
                .map(sales -> new CustomerSales(sales.name(), sales.totalSales(),
                        sales.totalSales().divide(BigDecimal.valueOf(days), 2, RoundingMode.UP)))
                .toList();
    }

    /** What each customer took in the range: item quantities, largest first. */
    public Map<String, List<CustomerItemSales>> customerItems(LocalDate start, LocalDate end) {
        return orderItemRepository.findCustomerItemsBetweenDates(start, end).stream()
                .collect(Collectors.groupingBy(CustomerItemSales::customer));
    }

    /** Who took each item in the range: customer quantities, largest first. */
    public Map<String, List<CustomerItemSales>> itemCustomers(LocalDate start, LocalDate end) {
        return orderItemRepository.findCustomerItemsBetweenDates(start, end).stream()
                .collect(Collectors.groupingBy(CustomerItemSales::item));
    }

    public List<ParticularSales> particularSales(LocalDate start, LocalDate end) {
        return orderItemRepository.findParticularSalesBetweenDates(start, end);
    }

    /** Sales for the 12 months ending at {@code current}, with rankings for the selected month. */
    public Trends trends(YearMonth selected, YearMonth current) {
        List<YearMonth> months = IntStream.range(0, MONTHS)
                .mapToObj(i -> current.minusMonths(MONTHS - 1 - i))
                .toList();
        YearMonth chosen = selected != null && months.contains(selected) ? selected : current;

        List<BigDecimal> totals = new ArrayList<>();
        Map<String, BigDecimal[]> quantities = new HashMap<>();
        Map<String, BigDecimal[]> amounts = new HashMap<>();
        // every item and customer gets a row, even with no sales
        particularRepository.findAll().forEach(particular -> quantities.put(particular.getName(), zeros()));
        customerRepository.findAllCustomerNames().forEach(name -> amounts.put(name, zeros()));
        List<Bar> topItems = List.of();
        List<Bar> topCustomers = List.of();

        for (int i = 0; i < MONTHS; i++) {
            YearMonth month = months.get(i);
            List<CustomerSales> customers =
                    orderRepository.findCustomerSalesBetweenDates(month.atDay(1), month.atEndOfMonth());
            List<ParticularSales> items = particularSales(month.atDay(1), month.atEndOfMonth());

            totals.add(customers.stream().map(CustomerSales::totalSales).reduce(BigDecimal.ZERO, BigDecimal::add));
            for (ParticularSales item : items) {
                quantities.computeIfAbsent(item.name(), name -> zeros())[i] = BigDecimal.valueOf(item.quantity());
            }
            for (CustomerSales customer : customers) {
                amounts.computeIfAbsent(customer.name(), name -> zeros())[i] = customer.totalSales();
            }
            if (month.equals(chosen)) {
                topItems = bars(items.stream().limit(TOP).map(ParticularSales::name).toList(),
                        items.stream().limit(TOP).map(item -> BigDecimal.valueOf(item.quantity())).toList());
                topCustomers = bars(customers.stream().limit(TOP).map(CustomerSales::name).toList(),
                        customers.stream().limit(TOP).map(CustomerSales::totalSales).toList());
            }
        }

        List<String> labels = months.stream().map(MONTH_LABEL::format).toList();
        List<Series> itemTrends = series(labels, quantities);
        List<Series> customerTrends = series(labels, amounts);
        return new Trends(chosen, months, bars(labels, totals), topItems, topCustomers,
                itemTrends, peakOf(itemTrends), customerTrends, peakOf(customerTrends));
    }

    /**
     * Ranks the series for one month, or for the whole period when monthIndex is negative.
     * All bars share one scale, so their lengths can be compared.
     */
    public List<Bar> compare(List<Series> series, int monthIndex) {
        Function<Series, BigDecimal> value = row -> monthIndex < 0 ? row.total() : row.months().get(monthIndex).value();
        List<Series> ranked = series.stream()
                .sorted(Comparator.comparing(value).reversed().thenComparing(Series::name))
                .toList();
        return bars(ranked.stream().map(Series::name).toList(), ranked.stream().map(value).toList());
    }

    /** One series per name, largest total first. */
    private static List<Series> series(List<String> labels, Map<String, BigDecimal[]> values) {
        return values.entrySet().stream()
                .map(entry -> {
                    List<Bar> months = bars(labels, List.of(entry.getValue()));
                    BigDecimal total = Arrays.stream(entry.getValue()).reduce(BigDecimal.ZERO, BigDecimal::add);
                    BigDecimal peak = Arrays.stream(entry.getValue()).reduce(BigDecimal.ZERO, BigDecimal::max);
                    return new Series(entry.getKey(), total, peak, months);
                })
                .sorted(Comparator.comparing(Series::total).reversed().thenComparing(Series::name))
                .toList();
    }

    private static BigDecimal peakOf(List<Series> series) {
        return series.stream().map(Series::peak).reduce(BigDecimal.ZERO, BigDecimal::max);
    }

    private static BigDecimal[] zeros() {
        BigDecimal[] values = new BigDecimal[MONTHS];
        Arrays.fill(values, BigDecimal.ZERO);
        return values;
    }

    private static List<Bar> bars(List<String> labels, List<BigDecimal> values) {
        BigDecimal max = values.stream().max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO);
        return IntStream.range(0, labels.size())
                .mapToObj(i -> new Bar(labels.get(i), values.get(i), percent(values.get(i), max)))
                .toList();
    }

    private static int percent(BigDecimal value, BigDecimal max) {
        if (max.signum() <= 0) {
            return 0;
        }
        return value.multiply(BigDecimal.valueOf(100)).divide(max, 0, RoundingMode.HALF_UP).intValue();
    }
}
