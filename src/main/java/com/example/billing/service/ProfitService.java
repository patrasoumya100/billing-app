package com.example.billing.service;

import com.example.billing.dto.CafeSales;
import com.example.billing.dto.ProductionReport;
import com.example.billing.dto.ProfitLoss;
import com.example.billing.licence.Features;
import com.example.billing.model.Counter;
import com.example.billing.model.Expense;
import com.example.billing.model.Order;
import com.example.billing.model.Screen;
import com.example.billing.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * Factory, café and snacks each have their own: sales, less GST, less the cost of goods, less expenses. The cost of goods is the raw material used and
 * wasted in the factory, and what was entered as Stock purchase for the café and snacks.
 */
@Service
@Transactional(readOnly = true)
public class ProfitService {

    private final OrderRepository orderRepository;
    private final CafeReportService cafeReports;
    private final CafeService cafeService;
    private final SnackBillService snackBills;
    private final SnackItemService snackItems;
    private final ProductionService productionService;
    private final ExpenseService expenseService;
    private final Features features;

    public ProfitService(OrderRepository orderRepository, CafeReportService cafeReports, CafeService cafeService,
                         SnackBillService snackBills, SnackItemService snackItems,
                         ProductionService productionService, ExpenseService expenseService, Features features) {
        this.orderRepository = orderRepository;
        this.cafeReports = cafeReports;
        this.cafeService = cafeService;
        this.snackBills = snackBills;
        this.snackItems = snackItems;
        this.productionService = productionService;
        this.expenseService = expenseService;
        this.features = features;
    }

    /** The parts of the business the shop has, factory first. */
    public List<Counter> sections() {
        // Clean Up serves every section, so it does not by itself give the shop a factory
        Set<String> names = new HashSet<>();
        features.screens().stream().filter(screen -> screen != Screen.CLEAN_UP && !screen.isOwnerOnly())
                .forEach(screen -> names.add(screen.getSection()));
        List<Counter> sections = new ArrayList<>();
        if (names.contains("Factory")) {
            sections.add(Counter.FACTORY);
        }
        if (names.contains("Café")) {
            sections.add(Counter.CAFE);
        }
        if (names.contains("Snacks")) {
            sections.add(Counter.SNACKS);
        }
        return sections;
    }

    /** One part's period, with its profit compared to that of {@code beforeFrom} to {@code beforeTo}. */
    public ProfitLoss report(Counter section, LocalDate from, LocalDate to, LocalDate beforeFrom, LocalDate beforeTo) {
        Set<String> unpriced = new TreeSet<>();
        ProfitLoss.Column column = column(section, from, to, unpriced);
        BigDecimal before = column(section, beforeFrom, beforeTo, new HashSet<>()).profit();
        Integer change = before.signum() == 0 ? null : column.profit().subtract(before)
                .multiply(BigDecimal.valueOf(100)).divide(before.abs(), 0, RoundingMode.HALF_UP).intValue();
        return new ProfitLoss(column, change, List.copyOf(unpriced));
    }

    private ProfitLoss.Column column(Counter section, LocalDate from, LocalDate to, Set<String> unpriced) {
        if (section == Counter.CAFE) {
            CafeSales sales = cafeReports.sales(from, to);
            var setting = cafeService.setting();
            return column("Café", section, sales.total(),
                    gst(sales, setting.isBillOfSupply(), setting.getGstin()), BigDecimal.ZERO, from, to);
        }
        if (section == Counter.SNACKS) {
            CafeSales sales = snackBills.sales(from, to);
            var setting = snackItems.setting();
            return column("Snacks", section, sales.total(),
                    gst(sales, setting.isBillOfSupply(), setting.getGstin()), BigDecimal.ZERO, from, to);
        }
        ProductionReport material = productionService.report(from, to);
        material.materials().stream()
                .filter(one -> !one.priced() && one.used().add(one.wasted()).signum() > 0)
                .forEach(one -> unpriced.add(one.name()));
        BigDecimal sales = orderRepository.findByDateBetween(from, to).stream().map(Order::getTotalAmount)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        return column("Factory", section, sales, BigDecimal.ZERO, material.usedCost().add(material.loss()), from, to);
    }

    /** GST is taken off only when the bills charge it: a Tax Invoice of a shop with a GSTIN. */
    private static BigDecimal gst(CafeSales sales, boolean billOfSupply, String gstin) {
        if (billOfSupply || gstin == null || gstin.isBlank()) {
            return BigDecimal.ZERO;
        }
        return sales.taxes().stream().map(tax -> tax.cgst().add(tax.sgst())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private ProfitLoss.Column column(String section, Counter counter, BigDecimal sales, BigDecimal gst,
                                     BigDecimal material, LocalDate from, LocalDate to) {
        BigDecimal cost = material;
        Map<String, BigDecimal> expenses = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Expense expense : expenseService.between(counter, from, to)) {
            if (expense.isCancelled()) {
                continue;
            }
            if (expense.getType().equalsIgnoreCase(ExpenseService.STOCK_PURCHASE)) {
                cost = cost.add(expense.getAmount());
            } else {
                expenses.merge(expense.getType(), expense.getAmount(), BigDecimal::add);
            }
        }
        return new ProfitLoss.Column(section, sales, gst, cost, expenses);
    }
}
