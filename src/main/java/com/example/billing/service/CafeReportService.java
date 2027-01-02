package com.example.billing.service;

import com.example.billing.dto.ChannelSales;
import com.example.billing.dto.CafeSales;
import com.example.billing.dto.CafeTax;
import com.example.billing.dto.CafeTrends;
import com.example.billing.dto.SalesOverview;
import com.example.billing.model.CafeBill;
import com.example.billing.model.CafeBillItem;
import com.example.billing.model.SaleUnit;
import com.example.billing.model.CafeMenuItem;
import com.example.billing.repository.CafeBillRepository;
import com.example.billing.repository.CafeMenuItemRepository;
import com.example.billing.repository.CafeRemovalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** The café's bills and sales over a period. */
@Service
@Transactional(readOnly = true)
public class CafeReportService {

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

    public List<CafeBill> billsBetween(LocalDate from, LocalDate to) {
        return billRepository.findBetween(from.atStartOfDay(), to.plusDays(1).atStartOfDay());
    }

    /** Each item at the counter and on each partner; orders still waiting for items have none to count. */
    @Transactional(readOnly = true)
    public ChannelSales channels(LocalDate from, LocalDate to) {
        return ChannelSales.of(billsBetween(from, to).stream().filter(CafeBill::isPaid)
                .flatMap(bill -> bill.getItems().stream().map(item -> new ChannelSales.Line(
                        bill.getPartnerOrderNo() != null ? bill.getPayment() : ChannelSales.COUNTER, item.getName(),
                        item.getQuantity(), item.getAmount(), item.getUnit()::show)))
                .toList());
    }

    /** How each sold line is counted, by its name: to write 250 g rather than 250. */
    public Map<String, SaleUnit> units(LocalDate from, LocalDate to) {
        Map<String, SaleUnit> units = new HashMap<>();
        billsBetween(from, to).stream().filter(CafeBill::isPaid).flatMap(bill -> bill.getItems().stream())
                .forEach(line -> units.put(line.getName(), line.getUnit()));
        return units;
    }

    public CafeSales sales(LocalDate from, LocalDate to) {
        List<CafeBill> all = billRepository.findBetween(from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        List<CafeBill> paid = all.stream().filter(CafeBill::isPaid).toList();

        Map<String, BigDecimal> byPayment = new LinkedHashMap<>();
        CafeBillService.PAYMENTS.forEach(way -> byPayment.put(way, BigDecimal.ZERO));
        Map<String, CafeSales.ItemSold> items = new TreeMap<>();
        Map<BigDecimal, CafeTax> taxes = new TreeMap<>();
        for (CafeBill bill : paid) {
            bill.getPaidBy().forEach((way, amount) -> byPayment.merge(way, amount, BigDecimal::add));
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
                removalRepository.findByRemovedAtBetweenOrderById(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                paid.stream().map(CafeBill::getDiscount).reduce(BigDecimal.ZERO, BigDecimal::add),
                paid.stream().map(CafeBill::getParcel).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /** Best sellers, menu items nobody bought, and takings by day and by hour, from paid bills. */
    public CafeTrends trends(LocalDate from, LocalDate to) {
        CafeSales sales = sales(from, to);
        List<CafeBill> paid = billRepository.findBetween(from.atStartOfDay(), to.plusDays(1).atStartOfDay())
                .stream().filter(CafeBill::isPaid).toList();

        // a line with a variation or add-on has a longer name than its menu item, so go by the item
        Set<Long> sold = paid.stream().flatMap(bill -> bill.getItems().stream()).map(CafeBillItem::getMenuItemId)
                .collect(java.util.stream.Collectors.toSet());

        return SalesTrends.of(sales, menuRepository.findAll().stream().filter(item -> !sold.contains(item.getId()))
                        .map(CafeMenuItem::getName).toList(),
                paid.stream().map(bill -> new SalesTrends.Visit(bill.getOpenedAt(), bill.getPaidAt(), bill.getTotal(),
                        bill.getCustomerName(), bill.getCustomerPhone()))
                        .toList(), from, to, units(from, to).values().stream().anyMatch(SaleUnit::isMeasured),
                overview(paid, from, to));
    }

    private SalesOverview overview(List<CafeBill> paid, LocalDate from, LocalDate to) {
        Map<Long, String> categories = new HashMap<>();
        menuRepository.findAll().forEach(item -> categories.put(item.getId(), item.getCategory()));
        // the same number of days, ending the day before
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        List<CafeBill> before = billsBetween(from.minusDays(days), from.minusDays(1)).stream()
                .filter(CafeBill::isPaid).toList();
        return SalesOverviews.of(paid.stream().map(bill -> sale(bill, categories)).toList(),
                before.stream().map(bill -> sale(bill, categories)).toList());
    }

    private SalesOverviews.Sale sale(CafeBill bill, Map<Long, String> categories) {
        Map<String, BigDecimal> lines = new LinkedHashMap<>();
        bill.getItems().forEach(line -> lines.merge(
                Objects.requireNonNullElse(categories.get(line.getMenuItemId()), "Other"),
                line.getAmount(), BigDecimal::add));
        // a split bill has no table, so go by the name, which it keeps
        String type = bill.getPartnerOrderNo() != null ? bill.getPayment()
                : bill.getTableName().startsWith("Takeaway") ? "Takeaway" : "Table";
        return new SalesOverviews.Sale(bill.getTotal(), bill.getParcel(), bill.getPaidBy(), type, lines);
    }

}
