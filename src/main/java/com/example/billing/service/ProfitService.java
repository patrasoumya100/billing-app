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
 * Sales, less GST, less the cost of goods, less expenses. The cost of goods is the raw material used and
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

    /** The period, with its profit compared to that of {@code beforeFrom} to {@code beforeTo}. */
    public ProfitLoss report(LocalDate from, LocalDate to, LocalDate beforeFrom, LocalDate beforeTo) {
        Set<String> unpriced = new TreeSet<>();
        List<ProfitLoss.Column> columns = columns(from, to, unpriced);
        ProfitLoss.Column total = add(columns);
        BigDecimal before = add(columns(beforeFrom, beforeTo, new HashSet<>())).profit();
        Integer change = before.signum() == 0 ? null : total.profit().subtract(before)
                .multiply(BigDecimal.valueOf(100)).divide(before.abs(), 0, RoundingMode.HALF_UP).intValue();
        return new ProfitLoss(columns, total, List.copyOf(total.expenses().keySet()), change,
                List.copyOf(unpriced));
    }

    private List<ProfitLoss.Column> columns(LocalDate from, LocalDate to, Set<String> unpriced) {
        // only the parts of the business the shop has
        Set<String> sections = new HashSet<>();
        // Clean Up serves every section, so it does not by itself give the shop a factory
        features.screens().stream().filter(screen -> screen != Screen.CLEAN_UP)
                .forEach(screen -> sections.add(screen.getSection()));
        List<ProfitLoss.Column> columns = new ArrayList<>();
        if (sections.contains("Factory")) {
            ProductionReport material = productionService.report(from, to);
            material.materials().stream()
                    .filter(one -> !one.priced() && one.used().add(one.wasted()).signum() > 0)
                    .forEach(one -> unpriced.add(one.name()));
            BigDecimal sales = orderRepository.findByDateBetween(from, to).stream().map(Order::getTotalAmount)
                    .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            columns.add(column("Factory", Counter.FACTORY, sales, BigDecimal.ZERO,
                    material.usedCost().add(material.loss()), from, to));
        }
        if (sections.contains("Café")) {
            CafeSales sales = cafeReports.sales(from, to);
            var setting = cafeService.setting();
            columns.add(column("Café", Counter.CAFE, sales.total(),
                    gst(sales, setting.isBillOfSupply(), setting.getGstin()), BigDecimal.ZERO, from, to));
        }
        if (sections.contains("Snacks")) {
            CafeSales sales = snackBills.sales(from, to);
            var setting = snackItems.setting();
            columns.add(column("Snacks", Counter.SNACKS, sales.total(),
                    gst(sales, setting.isBillOfSupply(), setting.getGstin()), BigDecimal.ZERO, from, to));
        }
        return columns;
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

    private static ProfitLoss.Column add(List<ProfitLoss.Column> columns) {
        BigDecimal sales = BigDecimal.ZERO, gst = BigDecimal.ZERO, cost = BigDecimal.ZERO;
        Map<String, BigDecimal> expenses = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ProfitLoss.Column column : columns) {
            sales = sales.add(column.sales());
            gst = gst.add(column.gst());
            cost = cost.add(column.cost());
            column.expenses().forEach((type, amount) -> expenses.merge(type, amount, BigDecimal::add));
        }
        return new ProfitLoss.Column("Total", sales, gst, cost, expenses);
    }
}
