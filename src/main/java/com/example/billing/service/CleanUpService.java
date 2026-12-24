package com.example.billing.service;

import com.example.billing.dto.CleanUpArea;
import com.example.billing.dto.CleanUpPreview;
import com.example.billing.dto.CleanUpPreview.BalanceChange;
import com.example.billing.model.CafeBill;
import com.example.billing.model.Order;
import com.example.billing.model.SnackBill;
import com.example.billing.repository.DailyOrderRepository;
import com.example.billing.repository.DailyTotalRepository;
import com.example.billing.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class CleanUpService {

    private final OrderRepository orderRepository;

    private final DailyOrderRepository dailyOrderRepository;
    private final DailyTotalRepository dailyTotalRepository;
    private final StockService stockService;
    private final CafeCleanUpService cafeCleanUpService;
    private final SnackBillService snackBillService;
    private final SnackItemService snackItemService;
    private final ProductionService productionService;

    public CleanUpService(OrderRepository orderRepository, DailyOrderRepository dailyOrderRepository,
                          DailyTotalRepository dailyTotalRepository, StockService stockService,
                          CafeCleanUpService cafeCleanUpService,
                          SnackBillService snackBillService, SnackItemService snackItemService,
                          ProductionService productionService) {
        this.productionService = productionService;
        this.snackBillService = snackBillService;
        this.snackItemService = snackItemService;
        this.cafeCleanUpService = cafeCleanUpService;
        this.stockService = stockService;
        this.dailyOrderRepository = dailyOrderRepository;
        this.dailyTotalRepository = dailyTotalRepository;
        this.orderRepository = orderRepository;
    }

    @Transactional(readOnly = true)
    public CleanUpPreview preview(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            throw new InvalidOrderException("The end date is before the start date.");
        }
        List<Order> orders = orderRepository.findByDateBetween(start, end);
        BigDecimal total = orders.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BalanceChange> changes = orders.stream().map(Order::getName).filter(Objects::nonNull).distinct().sorted()
                .map(name -> new BalanceChange(name,
                        orZero(orderRepository.findOldDueByCustomerName(name)),
                        orZero(orderRepository.findOldDueOutsideDates(name, start, end))))
                .filter(change -> change.before().compareTo(change.after()) != 0)
                .toList();
        Map<CleanUpArea, Integer> records = new LinkedHashMap<>();
        records.put(CleanUpArea.BILLS, orders.size());
        records.put(CleanUpArea.DAILY, dailyOrderRepository.findByOrderDateBetween(start, end).size()
                + dailyTotalRepository.findByOrderDateBetween(start, end).size());
        records.put(CleanUpArea.STOCK, stockService.countsBetween(start, end));
        records.put(CleanUpArea.RAW_MATERIAL, productionService.recordsBetween(start, end));
        List<CafeBill> cafeBills = cafeCleanUpService.closedBills(start, end);
        records.put(CleanUpArea.CAFE_BILLS, cafeBills.size());
        records.put(CleanUpArea.CAFE_STOCK, cafeCleanUpService.stockEntries(start, end).size());
        List<SnackBill> snackBills = snackBillService.billsBetween(start, end);
        records.put(CleanUpArea.SNACK_BILLS, snackBills.size());
        records.put(CleanUpArea.SNACK_STOCK, snackItemService.entriesBetween(start, end).size());
        BigDecimal snackSales = snackBills.stream().filter(SnackBill::isPaid).map(SnackBill::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CleanUpPreview(start, end, orders.size(), total, changes, cafeCleanUpService.sales(cafeBills),
                snackSales, records);
    }

    /**
     * Deletes the records of the chosen areas dated in the range. With keepBalances, customers whose
     * balance would change get an entry carrying it forward, so they still owe the same amount.
     * Returns the number of bills deleted.
     */
    @Transactional
    public int cleanUp(LocalDate start, LocalDate end, Set<CleanUpArea> areas, boolean keepBalances) {
        if (areas.isEmpty()) {
            throw new InvalidOrderException("Tick at least one area to delete.");
        }
        CleanUpPreview preview = preview(start, end);
        boolean bills = areas.contains(CleanUpArea.BILLS);
        boolean daily = areas.contains(CleanUpArea.DAILY);
        if (areas.contains(CleanUpArea.RAW_MATERIAL)) {
            productionService.deleteRecords(start, end);
        }
        if (areas.contains(CleanUpArea.SNACK_BILLS)) {
            snackBillService.delete(start, end);
        }
        if (areas.contains(CleanUpArea.SNACK_STOCK)) {
            snackItemService.deleteEntries(start, end);
        }
        if (areas.contains(CleanUpArea.CAFE_BILLS)) {
            cafeCleanUpService.deleteBills(start, end);
        }
        if (areas.contains(CleanUpArea.CAFE_STOCK)) {
            cafeCleanUpService.deleteStockEntries(start, end);
        }
        // before the days it is worked out from are gone
        if (areas.contains(CleanUpArea.STOCK)) {
            stockService.resetLeftover(start, end);
        } else if (bills || daily) {
            stockService.keepLeftover(start, end);
        }
        if (daily) {
            dailyOrderRepository.deleteAll(dailyOrderRepository.findByOrderDateBetween(start, end));
            dailyTotalRepository.deleteAll(dailyTotalRepository.findByOrderDateBetween(start, end));
        }
        if (!bills) {
            return 0;
        }
        orderRepository.deleteAll(orderRepository.findByDateBetween(start, end));
        if (keepBalances) {
            preview.balanceChanges().forEach(change -> carryForward(change.name(), change.before()));
        }
        return preview.orders();
    }

    private void carryForward(String name, BigDecimal balance) {
        Order order = new Order();
        order.setName(name);
        order.setDate(LocalDate.now());
        order.setOldDue(balance);
        order.setTotalPayable(balance);
        order.setInvoiceNo(ThreadLocalRandom.current().nextInt(10_000_000, 100_000_000));
        orderRepository.save(order);
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
