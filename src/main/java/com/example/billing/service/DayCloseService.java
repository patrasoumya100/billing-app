package com.example.billing.service;

import com.example.billing.model.Counter;
import com.example.billing.model.DayClose;
import com.example.billing.repository.CafeBillRepository;
import com.example.billing.repository.DayCloseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Closing a counter's day: the cash counted against what should be there. */
@Service
@Transactional
public class DayCloseService {

    private final DayCloseRepository repository;
    private final ExpenseService expenseService;
    private final CafeReportService cafeReportService;
    private final SnackBillService snackBillService;
    private final CafeBillRepository cafeBillRepository;
    private final CustomerAccountService accounts;

    public DayCloseService(DayCloseRepository repository, ExpenseService expenseService,
                           CafeReportService cafeReportService, SnackBillService snackBillService,
                           CafeBillRepository cafeBillRepository, CustomerAccountService accounts) {
        this.accounts = accounts;
        this.repository = repository;
        this.expenseService = expenseService;
        this.cafeReportService = cafeReportService;
        this.snackBillService = snackBillService;
        this.cafeBillRepository = cafeBillRepository;
    }

    /** Paid bills of the day by way of payment, as they stand now. */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> sales(Counter counter, LocalDate day) {
        return counter == Counter.CAFE ? cafeReportService.sales(day, day).byPayment()
                : snackBillService.sales(day, day).byPayment();
    }

    @Transactional(readOnly = true)
    public BigDecimal cashCollected(Counter counter, LocalDate day) {
        return accounts.cashCollected(counter, day);
    }

    @Transactional(readOnly = true)
    public Optional<DayClose> closing(Counter counter, LocalDate day) {
        return repository.findByCounterAndDay(counter.name(), day);
    }

    /** What was counted at the last closing before this day, or zero. */
    @Transactional(readOnly = true)
    public BigDecimal suggestedOpening(Counter counter, LocalDate day) {
        return repository.findFirstByCounterAndDayBeforeOrderByDayDesc(counter.name(), day)
                .map(DayClose::getCounted).orElse(BigDecimal.ZERO);
    }

    @Transactional(readOnly = true)
    public List<DayClose> recent(Counter counter) {
        return repository.findTop30ByCounterOrderByDayDesc(counter.name());
    }

    /** Café orders not yet paid, which today's sales do not include. */
    @Transactional(readOnly = true)
    public int unpaidOrders(Counter counter) {
        return counter == Counter.CAFE ? cafeBillRepository.findByStatusOrderById("OPEN").size() : 0;
    }

    /** Online orders whose items are still to be entered, so their stock has not left yet. */
    @Transactional(readOnly = true)
    public int pendingOrders(Counter counter) {
        return counter == Counter.CAFE
                ? (int) cafeBillRepository.findByOrderAmountNotNullAndStatusOrderById("PAID").stream()
                        .filter(com.example.billing.model.CafeBill::isPending).count()
                : counter == Counter.SNACKS ? snackBillService.pendingOnline().size() : 0;
    }

    /** True when bills were changed after the day was closed. */
    @Transactional(readOnly = true)
    public boolean salesChanged(Counter counter, DayClose closed) {
        Map<String, BigDecimal> now = sales(counter, closed.getDay());
        return java.util.stream.Stream.concat(now.keySet().stream(), closed.getSales().keySet().stream())
                .anyMatch(way -> now.getOrDefault(way, BigDecimal.ZERO)
                        .compareTo(closed.getSales().getOrDefault(way, BigDecimal.ZERO)) != 0);
    }

    public DayClose close(Counter counter, LocalDate day, String opening, String counted) {
        if (day == null || day.isAfter(LocalDate.now())) {
            throw new InvalidCashException("Choose today or an earlier date.");
        }
        BigDecimal start = Money.read(opening, "Enter the opening cash, or 0.");
        BigDecimal cash = Money.read(counted, "Enter the cash you counted.");
        if (closing(counter, day).isPresent()) {
            throw new InvalidCashException("That day is already closed.");
        }
        DayClose closed = new DayClose(counter, day, start, sales(counter, day),
                expenseService.cashSpent(counter, day), cash, LocalDateTime.now());
        closed.setCashCollected(accounts.cashCollected(counter, day));
        return repository.save(closed);
    }

    /** Removes the closing, so the day can be corrected and closed again. */
    public void reopen(Counter counter, LocalDate day) {
        repository.delete(closing(counter, day)
                .orElseThrow(() -> new InvalidCashException("That day is not closed.")));
    }
}
